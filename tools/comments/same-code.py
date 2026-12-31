#!/usr/bin/env python3
"""Proves a change touched only comments (or only formatting): every Java file that differs from BASE (default HEAD)
must have, with its comments taken out, the same code token for token. Unused Javadoc {@link} imports may come and go,
while wildcard changes, package swaps, or imports matching code tokens fail. A file added or deleted fails, as does any
other file changed.

    tools/comments/same-code.py [--formatting-only] [BASE [HEAD_REF]]
"""
import json
import os
import re
import subprocess
import sys

SPOTLESS_TEXT_EXTS = ('.css', '.html', '.js', '.sh', '.py', '.mjs', '.yml', '.properties')
_IMPORT_LINE = re.compile(r'^[ \t]*import[ \t]+(static[ \t]+)?([^;\n]+);', re.M)
_IMPORT_STRIP = re.compile(r'^[ \t]*import[ \t]+[^;\n]+;', re.M)
_MD_HEADING = re.compile(r'^[ \t]*#{1,6}[ \t]+.*$', re.M)
_MD_TABLE_SEP = re.compile(r'^([ \t]*\|[\s|:-]+\|[ \t]*)$', re.M)


def _lex(text):
    """Scans Java source once, returning (code_tokens, comment_bodies) while keeping literals intact."""
    stripped = _IMPORT_STRIP.sub('', text)
    out, plain, comments = [], [], []
    i, n = 0, len(stripped)

    def flush():
        if plain:
            out.extend(re.findall(r'\w+|\S', ''.join(plain)))
            plain.clear()

    while i < n:
        if stripped.startswith('"""', i):
            end = stripped.find('"""', i + 3)
            while end != -1 and stripped[end - 1] == '\\':
                end = stripped.find('"""', end + 1)
            end = n if end == -1 else end + 3
            flush()
            out.append(stripped[i:end])
            i = end
        elif stripped[i] in '"\'':
            quote, j = stripped[i], i + 1
            while j < n and stripped[j] != quote:
                j += 2 if stripped[j] == '\\' else 1
            end = min(j + 1, n)
            flush()
            out.append(stripped[i:end])
            i = end
        elif stripped.startswith('//', i):
            end = stripped.find('\n', i)
            end = n if end == -1 else end
            comments.append(('line', stripped[i + 2 : end]))
            i = end
            plain.append(' ')
        elif stripped.startswith('/*', i):
            end = stripped.find('*/', i + 2)
            body = stripped[i + 2 :] if end == -1 else stripped[i + 2 : end]
            comments.append(('block', body))
            i = n if end == -1 else end + 2
            plain.append(' ')
        else:
            plain.append(stripped[i])
            i += 1
    flush()
    return out, comments


def code(text):
    """The file's tokens without its comments (names, numbers and each other character, however the formatter spaced
    them), strings, text blocks and character literals kept whole.
    """
    return _lex(text)[0]


def comment_words(text):
    """All comment text collapsed to single-space-separated words, ignoring comment delimiters and leading '*'."""
    _, comments = _lex(text)
    words = []
    for kind, body in comments:
        if kind == 'line':
            words.extend(body.split())
        else:
            for line in body.splitlines():
                cleaned = line.strip().lstrip('*').strip()
                if cleaned:
                    words.extend(cleaned.split())
    return ' '.join(words)


def _extract_imports(text):
    imports = set()
    for m in _IMPORT_LINE.finditer(text):
        is_static = bool(m.group(1))
        target = re.sub(r'\s+', '', m.group(2))
        imports.add((is_static, target))
    return imports


def imports_safe(old_text, new_text, code_tokens):
    """True if imports didn't change, or only unused single-type imports (e.g. for Javadoc {@link}) were added/removed."""
    old_imports = _extract_imports(old_text)
    new_imports = _extract_imports(new_text)
    if old_imports == new_imports:
        return True

    old_by_name = {}
    for is_static, target in old_imports:
        if not target.endswith('.*'):
            old_by_name.setdefault((is_static, target.rsplit('.', 1)[-1]), set()).add(target)

    new_by_name = {}
    for is_static, target in new_imports:
        if not target.endswith('.*'):
            new_by_name.setdefault((is_static, target.rsplit('.', 1)[-1]), set()).add(target)

    for key in old_by_name.keys() & new_by_name.keys():
        if old_by_name[key] != new_by_name[key]:
            return False

    for _, target in old_imports ^ new_imports:
        if target.endswith('.*'):
            return False
        simple = target.rsplit('.', 1)[-1]
        if simple in code_tokens:
            return False
    return True


def java_comments_only(old_text, new_text):
    old_code = code(old_text)
    new_code = code(new_text)
    return old_code == new_code and imports_safe(old_text, new_text, set(old_code))


def java_formatting_only(old_text, new_text):
    return java_comments_only(old_text, new_text) and comment_words(old_text) == comment_words(new_text)


def json_formatting_only(old_text, new_text):
    try:
        return json.loads(old_text) == json.loads(new_text)
    except ValueError:
        return False


def _norm_markdown(text):
    collapsed_tables = _MD_TABLE_SEP.sub(lambda m: re.sub(r'-+', '-', m.group(1)), text)
    return re.sub(r'\s+', '', collapsed_tables)


def markdown_formatting_only(old_text, new_text):
    old_headings = [' '.join(h.split()) for h in _MD_HEADING.findall(old_text)]
    new_headings = [' '.join(h.split()) for h in _MD_HEADING.findall(new_text)]
    return old_headings == new_headings and _norm_markdown(old_text) == _norm_markdown(new_text)


def trailing_ws_formatting_only(old_text, new_text):
    return [line.rstrip() for line in old_text.splitlines()] == [line.rstrip() for line in new_text.splitlines()]


def _git(*args):
    return subprocess.run(['git', *args], capture_output=True, text=True, check=True).stdout


def _read_new(path, head_ref):
    if head_ref is None:
        return open(path, encoding='utf-8').read()
    return _git('show', f'{head_ref}:{path}')


def _parse_args(argv):
    formatting_only = False
    refs = []
    for arg in argv:
        if arg == '--formatting-only':
            formatting_only = True
        elif arg in ('-h', '--help'):
            print(__doc__.strip())
            sys.exit(0)
        elif arg.startswith('-'):
            print(f'unknown option: {arg}', file=sys.stderr)
            sys.exit(2)
        else:
            refs.append(arg)
    if len(refs) > 2:
        print('usage: same-code.py [--formatting-only] [BASE [HEAD_REF]]', file=sys.stderr)
        sys.exit(2)
    base = refs[0] if refs else 'HEAD'
    head_ref = refs[1] if len(refs) == 2 else None
    return formatting_only, base, head_ref


def main():
    formatting_only, base, head_ref = _parse_args(sys.argv[1:])
    diff_args = ['diff', '--name-status', base] + ([head_ref] if head_ref is not None else [])
    changed = [line.split('\t') for line in _git(*diff_args).splitlines()]
    if head_ref is None:
        changed += [['A', p] for p in _git('ls-files', '--others', '--exclude-standard').splitlines()]
    failed = 0
    for status, *paths in changed:
        path = paths[-1]
        if status != 'M':
            label = 'ADDED' if status == 'A' else 'DELETED' if status == 'D' else status
            print(f'{label:10} {path}')
            failed += 1
            continue
        is_java = path.endswith('.java')
        is_fmt_other = formatting_only and (path.endswith(('.md', '.json')) or path.endswith(SPOTLESS_TEXT_EXTS))
        if not is_java and not is_fmt_other:
            print(f'{"NOT FMT" if formatting_only else "NOT JAVA":10} {path}')
            failed += 1
            continue
        old_text = _git('show', f'{base}:{path}')
        new_text = _read_new(path, head_ref)
        if is_java:
            ok = java_formatting_only(old_text, new_text) if formatting_only else java_comments_only(old_text, new_text)
            if not ok:
                print(f'{"FORMAT" if formatting_only else "CODE":10} {path}')
                failed += 1
        elif path.endswith('.md'):
            if not markdown_formatting_only(old_text, new_text):
                print(f'MARKDOWN   {path}')
                failed += 1
        elif path.endswith('.json'):
            if not json_formatting_only(old_text, new_text):
                print(f'JSON       {path}')
                failed += 1
        else:
            if not trailing_ws_formatting_only(old_text, new_text):
                print(f'CONTENT    {path}')
                failed += 1
    noun = 'more than formatting' if formatting_only else 'more than comments'
    print(f'{len(changed)} files, {failed} with {noun} changed')
    sys.exit(1 if failed else 0)


if __name__ == '__main__':
    main()
