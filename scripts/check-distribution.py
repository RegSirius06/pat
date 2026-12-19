"""Audit the two public JARs, standalone plugin, and documentation links after building."""
from pathlib import Path
import re
import zipfile

ROOT = Path(__file__).resolve().parents[1]
version = next(s.split('=', 1)[1] for s in (ROOT / 'gradle.properties').read_text().splitlines()
               if s.startswith('patVersion='))
artifacts = {
    'runtime': ROOT / f'build/libs/pat-neoforge-{version}.jar',
    'cli': ROOT / f'build/libs/pat-core-{version}.jar',
    'plugin': ROOT / f'pat-gradle-plugin/build/libs/pat-gradle-plugin-{version}.jar',
}


def require(condition, message):
    if not condition:
        raise SystemExit(message)


for kind, path in artifacts.items():
    with zipfile.ZipFile(path) as jar:
        require(jar.testzip() is None, f'Damaged archive: {path.name}')
        names = set(jar.namelist())
        for notice in ('LICENSE', 'NOTICE'):
            require(jar.read(f'META-INF/{notice}') == (ROOT / notice).read_bytes(),
                    f'Wrong {notice} in {path.name}')
        require('pat/PatCompiler.class' in names, f'Compiler missing in {path.name}')
        # Downstream projects can depend on PAT, never the reverse. Check the actual
        # bytecode (including embedded resource identifiers), metadata and asset paths.
        for name in names:
            if not name.endswith('/'):
                require(b'mineenergy' not in name.lower().encode() and
                        b'mineenergy' not in jar.read(name).lower(),
                        f'Downstream reference in {path.name}: {name}')
            if name.endswith('.class'):
                require(re.fullmatch(r'(?:patgui/|pat/(?:neoforge/(?:mixin/)?|gradle/)?)[^/]+\.class', name), name)
                require(not name.endswith('Tests.class'), name)
                require(not name.startswith('pat/neoforge/') or kind == 'runtime', name)
                require(not name.startswith('pat/gradle/') or kind == 'plugin', name)
            require(not name.startswith('patgui/') or kind=='runtime', name)
            require(not name.startswith(('assets/', 'data/')) or
                    (kind=='runtime' and name.startswith(('assets/patgui/',)) or kind=='runtime' and name=='assets/'),name)
        descriptor = 'META-INF/neoforge.mods.toml'
        require((descriptor in names) == (kind == 'runtime'), path.name)
        if kind == 'runtime':
            toml = jar.read(descriptor).decode()
            dependency_ids = re.findall(r'(?m)^modId\s*=\s*"([^"]+)"', toml)
            require(sorted(dependency_ids) == ['minecraft', 'neoforge', 'pat'],
                    f'Unexpected runtime dependency list: {dependency_ids}')
            require(toml.count('[[mods]]') == 1 and 'modId="pat"' in toml, descriptor)
            require(f'version="{version}"' in toml and 'license="MIT"' in toml, descriptor)
            require({'patgui/PatScreen.class','assets/patgui/gui/alloy.patgui','pat/neoforge/PatMod.class', 'pat/shaders/raster.comp'} <= names, path.name)
        elif kind == 'cli':
            require(b'Main-Class: pat.PatCli' in jar.read('META-INF/MANIFEST.MF'), path.name)
        else:
            require('META-INF/gradle-plugins/pat.resources.properties' in names, path.name)
    print(f'PASS: {path.name}')

for page in [*ROOT.glob('*.md'), *(ROOT / 'docs').glob('*.md')]:
    for link in re.findall(r'\]\(([^)#]+)', page.read_text(encoding='utf-8')):
        require('://' in link or (page.parent / link).exists(), f'{page.name}: broken link {link}')
print('PASS: local documentation links')
