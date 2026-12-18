"""Bundle the actual PAT textures and sample layout for an offline drag editor."""
from pathlib import Path
import base64,subprocess,tempfile,json,sys
base=Path(__file__).resolve().parents[2]
gui=base/'src/main/resources/assets/patgui'
guild=base/'pat-guild/resources/assets/patguild'
jar=Path(sys.argv[1]) if len(sys.argv)>1 else base/'build/libs/pat-core-1.2.0.jar'
files=[*sorted((gui/'textures/gui').glob('*.pat')),guild/'textures/block/bench.pat',
       guild/'textures/entity/villager/profession/engineer.pat']
images={}
with tempfile.TemporaryDirectory() as d:
    for f in files:
        out=Path(d)/(f.stem+'.png')
        subprocess.run(['java','-jar',str(jar),'compile',str(f),str(out)],check=True)
        images[f.stem]='data:image/png;base64,'+base64.b64encode(out.read_bytes()).decode()
page=Path(__file__).with_name('editor.in').read_text().replace('__ATLAS__',json.dumps(images)).replace('__LAYOUT__',json.dumps((gui/'gui/alloy.patgui').read_text()))
(base/'build/PAT-1.2.0-Studio.html').write_text(page)
