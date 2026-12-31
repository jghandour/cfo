"""Wraps comment lines past 120 columns in the Java files given: a one-line /** ... */ becomes a block, a block's
paragraph with a long line is rewrapped, and a long @param or @return wraps under itself. A list (<ul>, <li> and the
lines indented under them) is left as it is. Code is never touched."""
import re, sys, textwrap
W = 120
def wrap(text, prefix):
    prot = re.sub(r'\{@[^}]*\}|`[^`]*`', lambda m: m.group(0).replace(' ', '\x00'), text)
    return [l.replace('\x00', ' ') for l in textwrap.wrap(prot, W, initial_indent=prefix, subsequent_indent=prefix,
                                                          break_long_words=False, break_on_hyphens=False)]
for path in sys.argv[1:]:
    lines = open(path).read().split('\n'); out = []; i = 0; changed = False
    while i < len(lines):
        l = lines[i]
        m = re.match(r'^(\s*)/\*\* (.*) \*/$', l)
        if m and len(l) > W:
            ind = m.group(1)
            out += [ind + '/**'] + wrap(m.group(2), ind + ' * ') + [ind + ' */']
            changed = True; i += 1
            continue
        m = re.match(r'^(\s*) \* (@(?:param|return)\b.*)$', l)
        if m and len(l) > W:
            ind = m.group(1); j = i + 1; text = m.group(2)
            # Its continuation lines, however indented (the hanging indent, or aligned under the description).
            while j < len(lines) and re.match(r'^' + re.escape(ind) + r' \*  +(?![@<])\S', lines[j]):
                text += ' ' + lines[j].strip()[1:].strip(); j += 1
            body = wrap(text, ind + ' * ')
            rest = ' '.join(b.strip()[1:].strip() for b in body[1:])
            out += [body[0]] + wrap(rest, ind + ' *     ') if len(body) > 1 else body
            changed = True; i = j
            continue
        m = re.match(r'^(\s*) \* (?![<@\s])(.*)$', l)
        if m:
            ind = m.group(1); j = i; para = []
            while j < len(lines):
                mm = re.match(r'^' + re.escape(ind) + r' \* (?![<@\s]|- )(.*)$', lines[j])
                if not mm or not mm.group(1).strip(): break
                para.append(lines[j]); j += 1
            if any(len(x) > W for x in para):
                text = ' '.join(re.sub(r'^\s*\* ', '', x.strip()) for x in para)
                out += wrap(text, ind + ' * '); changed = True; i = j
                continue
            out += para or [l]; i = j if para else i + 1
            continue
        out.append(l); i += 1
    if changed:
        open(path, 'w').write('\n'.join(out))
        print('wrapped', path)
