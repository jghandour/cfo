package com.jagsits.financial.common.reference;

import java.util.List;
import tools.jackson.databind.JsonNode;

/**
 * A reference data file (one class per file): where its values come from, how far they're verified, and notes on them
 * (what each value means, values published but not used, anything to verify). Reading checks that every file has a
 * status and at least one source.
 */
public interface ReferenceFile {

    /** verified, partial or conflict (see reference/README.md). */
    ReferenceTable.Status getStatus();

    List<Source> getSources();

    /** Free-form, keyed by what each note is about (`general` for the file as a whole). */
    JsonNode getNotes();
}
