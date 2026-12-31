package com.jagsits.financial.app;

import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.form.AmountsTaken;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.springframework.core.ResolvableType;
import org.springframework.http.HttpOutputMessage;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.ObjectReader;
import tools.jackson.databind.json.JsonMapper;

/**
 * Reads a request body with a list for the amounts moved to their lines' precision, kept on the request, and writes
 * the response with a warning for each ({@link AmountsTaken#withWarnings}).
 */
class AmountsTakenConverter extends JacksonJsonHttpMessageConverter {

    static final String REQUEST_ATTRIBUTE = AmountsTakenConverter.class.getName();

    AmountsTakenConverter(JsonMapper mapper) {
        super(mapper);
    }

    @Override
    // unchecked: only customizeReader sets it, to a list of Warning. ReferenceEquality: whether the object was wrapped.
    @SuppressWarnings({"unchecked", "ReferenceEquality"})
    protected void writeInternal(
            Object object, ResolvableType type, HttpOutputMessage outputMessage, @Nullable Map<String, Object> hints)
            throws IOException {
        var request = RequestContextHolder.getRequestAttributes();
        var taken = request == null ? null : request.getAttribute(REQUEST_ATTRIBUTE, RequestAttributes.SCOPE_REQUEST);
        // A 400's problem, the request refused after it was read, carries its errors, not the amounts taken.
        var warned = taken instanceof List<?> notes && !(object instanceof ProblemDetail)
                ? AmountsTaken.withWarnings(object, (List<Warning>) notes)
                : object;
        super.writeInternal(warned, warned == object ? type : ResolvableType.forInstance(warned), outputMessage, hints);
    }

    @Override
    protected ObjectReader customizeReader(ObjectReader reader, JavaType javaType) {
        var request = RequestContextHolder.getRequestAttributes();
        if (request == null) {
            return reader;
        }
        var taken = new ArrayList<Warning>();
        request.setAttribute(REQUEST_ATTRIBUTE, taken, RequestAttributes.SCOPE_REQUEST);
        return AmountsTaken.recording(reader, taken);
    }
}
