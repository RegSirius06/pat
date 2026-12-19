from pathlib import Path
import sys
import os
os.chdir(Path(__file__).resolve().parents[1])
from studio import Editor,tk,ttk,hud_profiles,move_hud
root=tk.Tk()
tabs=ttk.Notebook(root);tabs.pack(fill="both",expand=True)
files=[*Path("examples/assets/orchard").rglob("*.*"),Path("src/main/resources/assets/patgui/gui/alloy.patgui"),next(Path("examples").rglob("*.pat")),next(Path("examples").rglob("*.patm"))]
files+=[Path("examples/assets/factory/rigs/turntable.patrig"),Path("examples/assets/workshop/visuals/exhaust.patfx"),Path("examples/assets/workshop/visuals/coil.pate")]
files+=[Path("examples/assets/workshop/visuals/"+name+".pate") for name in ("rover","modules")]
for p in files:
    tab=Editor(tabs,p.resolve());tabs.add(tab,text=p.name);tabs.select(tab)
    root.update();tab.refresh()
    print(tab.message.cget("text"))
    assert hasattr(tab,"valid")
    if p.suffix==".properties":
        k=next(iter(hud_profiles(tab.contents())))
        result=move_hud(tab.contents(),k,123,21)
        assert hud_profiles(result)[k]["x"]==123 and hud_profiles(result)[k]["y"]==21
        assert move_hud(result,k,24,15)==tab.contents()
    if p.suffix==".pat":
        from types import SimpleNamespace
        tab.pencil="#123456"
        tab.press(SimpleNamespace(x=tab.area[0]+1,y=tab.area[1]+1))
        tab.refresh()
        assert "pixel 0 0 #123456" in tab.valid
    if p.suffix==".patscene":
        old=tab.canvas.find_all()
        tab.text.insert("end","invalid")
        tab.refresh()
        assert tab.canvas.find_all()==old and 'OK' not in tab.message.cget("text")
        tab.text.edit_undo()
        assert tab.contents()==tab.disk
        tab.refresh()
        assert "OK" in tab.message.cget("text")
root.destroy()
