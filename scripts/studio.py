#!/usr/bin/env python3
"""PAT Studio. Python 3 + Tk, no game or network. Project resources stay in their directories."""
import json
import re
import math
from tkinter import colorchooser
import os
import subprocess
import sys
import tempfile
import tkinter as tk
from pathlib import Path
from tkinter import ttk, filedialog, messagebox

BASE = Path(__file__).resolve().parent
JAR = next(iter(sorted(BASE.glob("pat-core-1.3.0.jar")) or sorted((BASE.parent/"build/libs").glob("pat-core-1.3.0.jar"))),None)
FORMATS = ".pat .patm .patrig .pate .patfx .patgui .patscene .patplan .json .properties".split()
def cli(*args):
    if not JAR: raise ValueError("Build patCoreJar or place pat-core next to studio.py")
    p=subprocess.run(["java","-Djava.awt.headless=true","-jar",str(JAR),*map(str,args)],
                     capture_output=True,text=True,timeout=25)
    if p.returncode: raise ValueError((p.stderr or p.stdout).strip())
    return p.stdout

HUD = re.compile(r"^(pat\.hud\.[\w-]+\.[\w.-]+\\?:[\w./-]+\.)(x|y|scale|alpha|compact|hidden)=(.*?)\s*$")
def hud_profiles(text):
    profiles={}
    for n,line in enumerate(text.splitlines(),1):
        field=HUD.fullmatch(line)
        if field:
            key,name,value=field.groups()
            try:
                if name in ("compact","hidden"):
                    if value not in ("true","false"):raise ValueError()
                    v=value=="true"
                else:
                    v=int(value)
                    lo,hi={"alpha":(24,255),"scale":(50,200)}.get(name,(-1000,1000))
                    if not lo<=v<=hi:raise ValueError()
                profiles.setdefault(key,{})[name]=v
            except ValueError:raise ValueError(f"Line {n}: invalid {name}")
    if not profiles:raise ValueError("No PAT HUD keys. Change a HUD setting in Ctrl+F8 first.")
    return profiles

def move_hud(text,key,x,y):
    lines=text.splitlines()
    for axis,value in [("x",x),("y",y)]:
        prefix=key+axis+"="
        replacement=prefix+str(max(-1000,min(1000,value)))
        if any(s.startswith(prefix) for s in lines):
            lines=[replacement if s.startswith(prefix) else s for s in lines]
        else:lines.append(replacement)
    return "\n".join(lines)+"\n"

def view(path,text,tick):
    """Produce a complete render before replacing the previous preview."""
    ext=path.suffix
    rows=[]
    if ext==".properties":
        for i,(key,data) in enumerate(hud_profiles(text).items()):
            z=data.get("scale",100)/100
            x=6+data.get("x",0);y=6+32*i+data.get("y",0)
            a=data.get("alpha",219)
            label=key.split(".",3)[-1][:-1].replace("\\","")
            if data.get("hidden"):label+=" (off)"
            rows.append((x,y,114*z,(17 if data.get("compact") else 25)*z,label,"hud"+str(i)))
            rows.append((x+3*z,y+13*z,87*z,3*z,"",f"#17{a:02x}aa"))
        return rows
    if ext==".json":
        book=json.loads(text)
        if isinstance(book,dict) and 'pages' in book:
            pages=book["pages"]
            if not isinstance(pages,list) or not pages:raise ValueError("pages must contain articles")
            known=set()
            for i,article in enumerate(pages,1):
                key=article.get("id",article.get("key"))
                if not article.get("title") or not key or key in known:raise ValueError(f"Page {i}: duplicate/missing ID or title")
                known.add(key)
            page=pages[min(tick,len(pages)-1)]
            for i,t in enumerate([page.get('chapter',''),page['title'],page.get('body',''),
                                  '   '.join(page.get('items',[]))]):
                rows.append((0,10+i*43,400,42,t,None))
            for i,part in enumerate(page.get("parts",[])[:7]):
                value=part.get("text",part.get("target",", ".join(part.get("items",[]))))
                rows.append((0,185+i*33,400,32,part["type"]+"  "+value,None))
        elif isinstance(book,dict) and ("layers" in book or "sounds" in book):
            if book.get("version")!=1: raise ValueError("Expected version 1")
            total=0
            rows.append((0,0,410,360,"",book.get("fog","#16243b")))
            for layer in book.get("layers",[]):
                copies=layer.get("copies",1)
                total+=copies
                if not isinstance(copies,int) or copies<1 or total>128:raise ValueError("Use 1–128 bodies")
                period=layer.get("period",0)
                for i in range(copies):
                    u=i/copies
                    trail=layer.get("trail",0)
                    angle=layer.get("phase",0)+(tick/period*math.tau if period else 0)+u*(-trail or math.tau)
                    distance=layer.get("distance",0)*2.2
                    r=layer.get("radius",12)*2.2*(1-u if trail else 1)
                    if r<=0:raise ValueError("Invalid radius")
                    rows.append((205+math.cos(angle)*distance-r,180+math.sin(angle)*distance-r,2*r,2*r,
                                 layer["texture"].split("/")[-1] if r>23 else "","#ffe396"))
            gain=book.get("gain",1)
            if not 0<=gain<=1:raise ValueError("Gain out of range")
            if not .5<=book.get("pitch",1)<=2 or not 0<=book.get("cooldown",0)<=1200:raise ValueError("Invalid pitch or cooldown")
            if not 0<=book.get("variation",0)<=.5:raise ValueError("Invalid pitch variation")
            for i in range(50):
                v=abs(math.sin(i*book.get("pitch",1)+tick/12))*gain
                rows.append((i*8,385-20*v,6,max(1,40*v),"","#59d4c2"))
            rows.append((0,401,400,18," / ".join(book.get("sounds",[])),None))
        else:
            for i,s in enumerate(json.dumps(book,indent=2,ensure_ascii=False).splitlines()[:24]):
                rows.append((5,18*i,388,18,s,None))
        return rows
    if ext==".patgui":
        for line in cli("layout",temporary(path,text)).splitlines()[1:]:
            kind,key,x,y,w,h,*_=line.split()
            rows.append((int(x),int(y),int(w),int(h),key,kind))
        return rows
    if ext in (".patscene",".patplan"):
        cli("inspect",temporary(path,text))
        state={}
        for i,s in enumerate(text.splitlines()[1:],2):
            s=s.strip()
            if not s or s.startswith('//'):continue
            if ext==".patplan":
                a,b,c,_,label,*_=s.split()
                x,y,z=map(float,(a,b,c));key=i
            else:
                start,end,layer,kind,key,*args=s.split(maxsplit=11)
                if int(start)>tick:continue
                state.pop(key,None)
                if kind in ("remove","sound") or int(end)<=tick:continue
                start,end=map(int,(start,end));t=(tick-start)/(end-start)
                x,y,z=[float(a)*(1-t)+float(b)*t for a,b in zip(args[:3],args[3:6])]
                label=args[-1]
            state[key]=(174+34*(x-z),170+15*(x+z)-38*y,64,28,label.split(':')[-1],i)
        return list(state.values())
    src=temporary(path,text)
    out=Path(tmp.name)/'frame.png'
    if ext==".pat":cli("compile",src,out)
    else:cli("render",src,"--output",out,"--tick",tick)
    return out.read_bytes()

tmp=tempfile.TemporaryDirectory()
def temporary(path,text):
    # Preserve the resource root for PAT model dependencies; do not write into the project.
    parent=next((x for x in path.parents if x.name=="assets"),None)
    root=Path(tmp.name)/("root"+str(abs(hash(str(path)))))
    if parent:
        rel=path.relative_to(parent)
        target=root/"assets"/rel
        target.parent.mkdir(parents=True,exist_ok=True)
        for directory in [parent,*reversed([x for x in path.parents if parent in x.parents])]:
            dest=root/"assets"/directory.relative_to(parent)
            for child in directory.iterdir():
                if child==path or child in path.parents or child.is_symlink():continue
                link=dest/child.name
                if not link.is_symlink():
                    if child.is_file() and child.suffix in FORMATS:link.write_bytes(child.read_bytes())
                    elif child.is_dir():
                        import shutil
                        if child.name in ("textures","models","pat","rigs","visuals"):
                            shutil.copytree(child,link,symlinks=True,dirs_exist_ok=True)
    else:
        root.mkdir(exist_ok=True,parents=True);target=root/path.name
    target.write_text(text,encoding="utf-8")
    return target

class Editor(ttk.Frame):
    def __init__(self,parent,path):
        super().__init__(parent)
        self.path=path
        self.text=tk.Text(self,undo=True,maxundo=250,wrap="none",width=58,font=("Monospace",11),
                          bg="#142339",fg="#e8f4ff",insertbackground="white",selectbackground="#366281")
        self.text.pack(side="left",expand=True,fill="both")
        tools=ttk.Frame(self);tools.pack(side="right",fill="both",expand=True)
        self.canvas=tk.Canvas(tools,bg="#0c1726",width=440,height=445,highlightthickness=0)
        self.canvas.pack(fill="both",expand=True)
        self.scale=ttk.Scale(tools,from_=0,to=220,command=lambda _:self.schedule())
        self.scale.pack(fill="x")
        self.message=ttk.Label(tools,wraplength=430,justify="left");self.message.pack(fill="x")
        row=ttk.Frame(tools);row.pack(fill="x")
        ttk.Button(row,text="Edit fields",command=self.fields).pack(side="left")
        ttk.Button(row,text="Pick colour",command=self.colour).pack(side="left")
        ttk.Button(row,text="Add",command=self.add).pack(side="left")
        ttk.Button(row,text="History",command=self.history).pack(side="left")
        self.pencil=None
        ttk.Button(row,text="Structure",command=self.structure).pack(side="left")
        if path.suffix==".pat":ttk.Button(row,text="Pencil",command=self.pick_pen).pack(side="left")
        self.text.bind("<Control-Return>",lambda _:self.fields())
        self.versions=[]
        self.pending=None
        self.drag=None
        self.load()
        self.text.bind("<<Modified>>",self.edit)
        self.canvas.bind("<ButtonPress-1>",self.press)
        self.canvas.bind("<ButtonRelease-1>",self.release)
        self.after(1250,self.watch)
    def structure(self):
        win=tk.Toplevel(self);win.title(self.path.name+" • Structure")
        tree=ttk.Treeview(win,columns=("line",),height=22)
        tree.heading("#0",text="Node");tree.heading("line",text="Line")
        tree.column("#0",width=480);tree.column("line",width=62)
        tree.pack(fill="both",expand=True)
        for i,raw in enumerate(self.contents().splitlines(),1):
            line=raw.strip()
            if not line or line.startswith(("//","!")) or line in ("end","{","}","]"):continue
            tree.insert("","end",text=raw[:90],values=(i,))
        def select(_):
            if not tree.selection():return
            pos=str(tree.item(tree.selection()[0],"values")[0])+".0"
            self.text.mark_set("insert",pos);self.text.see(pos)
            self.text.tag_remove("sel","1.0","end");self.text.tag_add("sel",pos,pos+" lineend")
        tree.bind("<<TreeviewSelect>>",select)
        tree.bind("<Double-1>",lambda e:(select(e),self.fields()))
    def pick_pen(self):
        self.pencil=None if self.pencil else colorchooser.askcolor("#61fed9",parent=self)[1]
        self.canvas.configure(cursor="crosshair" if self.pencil else "")
    def watch(self):
        if self.path.is_file() and self.path.stat().st_mtime_ns!=self.stamp:
            if self.contents()==self.disk:self.load()
            else:self.message.config(text="External change • save a copy or reload before overwriting")
        self.after(1250,self.watch)
    def contents(self):return self.text.get("1.0","end-1c")
    def load(self):
        self.stamp=self.path.stat().st_mtime_ns
        self.disk=self.path.read_text(encoding="utf-8")
        if self.path.suffix==".patscene":
            line=next((x for x in self.disk.splitlines() if x.strip().startswith("patscene ")), "")
            if line.split() and line.split()[-1].isdigit(): self.scale.configure(to=max(1,int(line.split()[-1])-1))
        self.text.delete("1.0","end");self.text.insert("1.0",self.disk)
        if self.path.suffix==".json":
            try:
                doc=json.loads(self.disk)
                self.scale.configure(to=max(1,len(doc["pages"])-1) if "pages" in doc else doc.get("day",220))
            except (TypeError,AttributeError,ValueError):pass
        self.text.edit_reset();self.text.edit_modified(False);self.schedule()
    def edit(self,_):
        if self.text.edit_modified():self.text.edit_modified(False);self.schedule()
    def schedule(self):
        if self.pending:self.after_cancel(self.pending)
        self.pending=self.after(350,self.refresh)
    def refresh(self):
        self.pending=None
        try:
            tick=int(self.scale.get())
            data=view(self.path,self.contents(),tick)
            c=self.canvas
            w=max(420,c.winfo_width());h=max(420,c.winfo_height())
            if isinstance(data,bytes):
                image=tk.PhotoImage(data=data,format="png")
                iw,ih=image.width(),image.height()
                if image.width()<120:image=image.zoom(max(1,min(w//image.width(),h//image.height())))
                else:image=image.subsample(max(1,(image.width()+w-1)//w))
                self.area=((w-image.width())/2,(h-image.height())/2,iw/image.width(),ih/image.height())
                self.image=image;c.delete("all");c.create_image(w/2,h/2,image=image)
            else:
                c.delete("all")
                self.zoom=min(w/420,h/420) if self.path.suffix!=".patgui" else min(w/245,h/230)
                for x,y,a,b,s,tag in data:
                    z=self.zoom
                    fill=tag if isinstance(tag,str) and re.fullmatch("#[0-9a-fA-F]{6}",tag) else "#244757" if tag not in ("OUTPUT","BAR") else "#996231"
                    c.create_rectangle(x*z,y*z,(x+a)*z,(y+b)*z,fill=fill,outline="#67cebe",tags=(str(tag),s.replace(" ","_")))
                    c.create_text((x+a*.5)*z,(y+b*.5)*z,text=s,width=a*z,fill="white",tags=(str(tag),s.replace(" ","_")))
            self.message.config(text=f"{self.path.name}   •   {tick}   •   OK")
            self.valid=self.contents()
            if not self.versions or self.versions[-1]!=self.valid:
                self.versions=(self.versions+[self.valid])[-24:]
        except Exception as e:self.message.config(text=f"{self.path.name}  ·  {e}")
    def press(self,e):
        self.drag=None
        if self.pencil and hasattr(self,"area") and self.contents()==self.valid:
            l,t,sx,sy=self.area
            x,y=math.floor((e.x-l)*sx),math.floor((e.y-t)*sy)
            if 0<=x<self.image.width()*sx and 0<=y<self.image.height()*sy:
                self.change("end-1c","end-1c",f"\npixel {x} {y} {self.pencil}\n")
            return
        tags=self.canvas.gettags("current")
        if self.path.suffix==".properties" and self.contents()==getattr(self,"valid",None):
            for item in reversed(self.canvas.find_overlapping(e.x,e.y,e.x,e.y)):
                tag=self.canvas.gettags(item)[0]
                if tag.startswith("hud"):
                    self.drag=(int(tag[3:]),e.x,e.y);break
            return
        if len(tags)<2 or self.contents()!=getattr(self,"valid",None):return
        for line,s in enumerate(self.contents().splitlines(),1):
            if (self.path.suffix==".patgui" and s.strip().split(" ")[0].endswith(":"+tags[1])) or str(line)==tags[0]:
                self.text.mark_set("insert",f"{line}.0");self.text.see("insert")
                self.text.tag_remove("sel","1.0","end");self.text.tag_add("sel",f"{line}.0",f"{line}.end")
                self.drag=(line,e.x,e.y);break
    def release(self,e):
        if not self.drag:return
        line,x,y=self.drag
        dx,dy=(e.x-x)/self.zoom,(e.y-y)/self.zoom
        if not dx and not dy:return
        if self.path.suffix==".properties":
            key,profile=list(hud_profiles(self.contents()).items())[line]
            self.change("1.0","end-1c",move_hud(self.contents(),key,profile.get("x",0)+round(dx),profile.get("y",0)+round(dy)))
            return
        a=self.text.get(f"{line}.0",f"{line}.end").split()
        if self.path.suffix==".patgui" and len(a)>=5:
            a[1]=str(int(a[1])+round(dx));a[2]=str(int(a[2])+round(dy))
        elif self.path.suffix in (".patscene",".patplan"):
            for i in ([0] if self.path.suffix==".patplan" else [5,8]):
                a[i]=str(round(float(a[i])+dx/34))
                a[i+1]=str(round(float(a[i+1])+(15*dx/34-dy)/38))
        else:return
        self.text.edit_separator();self.text.replace(f"{line}.0",f"{line}.end"," ".join(a));self.text.edit_separator()
    def change(self,first,last,data):
        self.text.edit_separator();self.text.replace(first,last,data);self.text.edit_separator()
        self.schedule()
    def history(self):
        win=tk.Toplevel(self);win.title(self.path.name+" • valid snapshots")
        listing=tk.Listbox(win,width=60);listing.pack(fill="both",expand=True)
        snapshots=list(self.versions)
        for i,v in enumerate(snapshots):listing.insert("end",f"{i+1}     {len(v)} chars     {v.splitlines()[0][:35]}")
        def restore(_):
            self.change("1.0","end-1c",snapshots[listing.index("active")]);win.destroy()
        listing.bind("<Double-1>",restore)
    def colour(self):
        line=self.text.index("insert").split(".")[0]
        text=self.text.get(line+".0",line+".end")
        match=re.search(r"#[a-fA-F0-9]{6}(?!\w)",text)
        if not match:
            self.message.config(text="Select a line containing a #RRGGBB colour");return
        colour=colorchooser.askcolor(match.group(),parent=self)[1]
        if colour:self.change(line+".0",line+".end",text[:match.start()]+colour+text[match.end():])
    def add(self):
        suffix=self.path.suffix
        if suffix==".json":
            try:
                data=json.loads(self.contents())
                if "pages" in data:
                    pages=data["pages"]
                    key=len(pages)
                    while any(p.get("id")==f"book:page_{key}" for p in pages):key+=1
                    pages.append(dict(id=f"book:page_{key}",title="Article",body="",parts=[]))
                    self.scale.configure(to=len(pages)-1);self.scale.set(len(pages)-1)
                elif "layers" in data:
                    data["layers"].append(dict(texture="minecraft:textures/environment/sun.png",distance=32,period=6000,radius=4))
                else:raise ValueError("Use a book or ambience profile")
                self.change("1.0","end-1c",json.dumps(data,ensure_ascii=False,indent=2)+"\n")
            except Exception as e:self.message.config(text=str(e))
            return
        i=len(self.contents().splitlines())+1
        templates={".pat":"pixel 0 0 #FF9966",".patm":"element 0 0 0 1 1 1\n    faces #particle\nend",
            ".patplan":f"{i} 0 0 ! minecraft:barrel",
            ".patscene":f"0 1 0 block part{i} 0 0 0 0 0 0 minecraft:barrel",
            ".pate":f"bone part{i} root\n    pivot 0 0 0\n    box 0 0 0 1 1 1\n        color #FF9966\n    end\nend",
            ".patfx":f"emitter spark{i} root\n    particle spark\n    rate 12\n    lifetime 14\nend"}
        if suffix not in templates:
            self.message.config(text="Select a line and use Edit fields");return
        self.change("end-1c","end-1c","\n"+templates[suffix]+"\n")
        self.text.see("end")
    def fields(self):
        line=self.text.index("insert").split(".")[0]
        source=self.contents()
        raw=self.text.get(line+".0",line+".end")
        doc=None
        if self.path.suffix==".json":
            try:
                doc=json.loads(source)
                values=doc["pages"][min(int(self.scale.get()),len(doc["pages"])-1)] if "pages" in doc else doc
                if not isinstance(values,dict):raise ValueError("Expected object")
            except Exception as e:self.message.config(text=str(e));return
        else:
            if self.path.suffix==".properties" and "=" in raw:
                name,value=raw.split("=",1)
                values={name:value}
            else:values={str(i):v for i,v in enumerate(raw.split(),1)}
        if not values:return
        win=tk.Toplevel(self);win.title(self.path.name+" • "+line)
        fields={}
        for i,(name,value) in enumerate(list(values.items())[:20]):
            ttk.Label(win,text=name).grid(row=i,column=0,padx=6)
            item=ttk.Entry(win,width=58)
            item.insert(0,value if isinstance(value,str) else json.dumps(value,ensure_ascii=False))
            item.grid(row=i,column=1,padx=5,pady=2);fields[name]=item
            if re.fullmatch(r"-?\d+(\.\d+)?",str(value)):
                def step(delta,entry=item):
                    try:v=float(entry.get())+delta
                    except ValueError:return
                    entry.delete(0,"end");entry.insert(0,f"{v:.8g}")
                for j,d in enumerate([-1,-.1,.1,1],2):
                    ttk.Button(win,width=4,text=f"{d:+}",command=lambda d=d,step=step:step(d)).grid(row=i,column=j)
        def apply():
            if self.contents()!=source:win.destroy();return
            try:
                if doc is None:
                    new=raw[:len(raw)-len(raw.lstrip())]+" ".join(fields[k].get() if k in fields else v for k,v in values.items())
                    if self.path.suffix==".properties" and "=" in raw:new=raw.split("=",1)[0]+"="+new
                    self.change(line+".0",line+".end",new)
                else:
                    for k,v in fields.items():values[k]=v.get() if isinstance(values[k],str) else json.loads(v.get())
                    self.change("1.0","end-1c",json.dumps(doc,ensure_ascii=False,indent=2)+"\n")
                win.destroy()
            except ValueError as e:messagebox.showerror("PAT",str(e),parent=win)
        ttk.Button(win,text="Apply",command=apply).grid(row=len(fields),column=1,pady=6)
    def save(self):
        self.refresh()
        if self.contents()!=getattr(self,"valid",None):return
        if not self.path.exists() or self.path.stat().st_mtime_ns!=self.stamp:
            messagebox.showwarning("PAT","File changed externally");return
        self.path.write_text(self.contents(),encoding="utf-8")
        self.disk=self.contents();self.stamp=self.path.stat().st_mtime_ns
    def export(self):
        name=filedialog.asksaveasfilename(initialfile=self.path.name)
        if name:Path(name).write_text(self.contents(),encoding="utf-8")

def main():
    root=tk.Tk();root.title("PAT Studio 1.3");root.geometry("1150x740")
    bar=ttk.Frame(root);bar.pack(fill="x")
    tabs=ttk.Notebook(root);tabs.pack(fill="both",expand=True)
    editors={}
    def active():return tabs.nametowidget(tabs.select()) if tabs.select() else None
    def load(p):
        p=Path(p).resolve()
        if p not in editors:
            editors[p]=Editor(tabs,p);tabs.add(editors[p],text=p.name)
        tabs.select(editors[p])
    def choose():
        for p in filedialog.askopenfilenames(filetypes=[("PAT"," ".join("*"+s for s in FORMATS))]):load(p)
    def project():
        folder=filedialog.askdirectory()
        if not folder:return
        window=tk.Toplevel(root);window.title(folder)
        files=tk.Listbox(window,width=100,height=30);files.pack(fill="both",expand=True)
        for p in sorted(Path(folder).rglob("*")):
            if p.suffix in FORMATS and p.is_file():files.insert("end",str(p.relative_to(folder)))
        files.bind("<Double-1>",lambda e:load(Path(folder)/files.get("active")))
    def batch():
        src=filedialog.askdirectory(title="Resource root containing assets/")
        if not src:return
        dest=filedialog.askdirectory(title="Output folder")
        if dest:
            try:messagebox.showinfo("PAT",cli("batch",src,dest))
            except Exception as e:messagebox.showerror("PAT",str(e))
    def command(name,fn,key=None):
        ttk.Button(bar,text=name,command=fn).pack(side="left",padx=2,pady=5)
        if key:root.bind("<Control-"+key+">",lambda e:fn())
    command("Project",project);command("Open",choose,"o")
    command("Save",lambda:active() and active().save(),"s")
    command("Save copy",lambda:active() and active().export())
    command("Undo",lambda:active() and active().text.event_generate("<<Undo>>"))
    command("Redo",lambda:active() and active().text.event_generate("<<Redo>>"))
    command("Batch",batch)
    command("Zed",lambda:active() and subprocess.Popen([os.environ.get("PAT_EDITOR","zed"),str(active().path)]))
    def close():
        if all(e.contents()==e.disk for e in editors.values()) or messagebox.askyesno("PAT","Discard unsaved edits?"):root.destroy()
    root.protocol("WM_DELETE_WINDOW",close)
    for p in sys.argv[1:]:load(p)
    root.mainloop()
if __name__=="__main__":main()
