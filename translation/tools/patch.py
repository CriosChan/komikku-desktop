#!/usr/bin/env python3
"""Edit the desktop patch of a Komikku source file by search/replace.

    translation/tools/patch.py <module> <path-in-source-root> < edits

<edits> is a sequence of blocks:
    @@@ old
    <exact text in the file>
    @@@ new
    <replacement>
    @@@ end
The edits apply on top of the existing patch (if any); translation/<module>/patches/<path>.patch is rewritten
as a unified diff against the untouched original in komikku/<module>.
"""
import difflib, os, subprocess, sys, tempfile

root = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', '..')
module, path = sys.argv[1], sys.argv[2]
for src in ('src/main/java', 'src/main/kotlin', 'src/commonMain/kotlin', 'src/androidMain/kotlin'):
    original = os.path.join(root, 'komikku', module, src, path)
    if os.path.isfile(original):
        break
else:
    sys.exit(f'no {path} in komikku/{module}')
patch_file = os.path.join(root, 'translation', module, 'patches', path + '.patch')

text = open(original).read()
if os.path.isfile(patch_file):
    with tempfile.NamedTemporaryFile('w', delete=False, suffix='.kt') as tmp:
        tmp.write(text)
    subprocess.run(['patch', '-s', tmp.name, patch_file], check=True)
    text = open(tmp.name).read()
    os.unlink(tmp.name)

blocks = sys.stdin.read().split('@@@ old\n')[1:]
for block in blocks:
    old, rest = block.split('@@@ new\n', 1)
    new = rest.split('@@@ end', 1)[0]
    if text.count(old) != 1:
        sys.exit(f'{path}: found {text.count(old)} times:\n{old}')
    text = text.replace(old, new)

orig_lines = open(original).read().splitlines(keepends=True)
diff = difflib.unified_diff(orig_lines, text.splitlines(keepends=True), f'a/{path}', f'b/{path}')
os.makedirs(os.path.dirname(patch_file), exist_ok=True)
open(patch_file, 'w').writelines(diff)
print(os.path.relpath(patch_file, root))
