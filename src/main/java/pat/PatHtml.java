package pat;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import pat.PatTransform.Affine;

/** A portable geometry inspection tool. No JavaScript expressions from source files. */
final class PatHtml {
    private PatHtml() {}
    static String render(Path file, String... inputs) throws IOException {
        file=file.toAbsolutePath().normalize();
        var base=PatSource.defaultRoot(file);
        if (base==null || base.getParent()==null || !base.getParent().endsWith("assets")
                || !file.getFileName().toString().endsWith(".patrig") || !file.startsWith(base.resolve("rigs")))
            throw new IllegalArgumentException("Expected assets/<namespace>/rigs/<name>.patrig");
        PatRig rig;
        try (var in=Files.newInputStream(file)) { rig=PatRig.read(in); }
        if (rig.rig().parts().size()>256) throw new IllegalArgumentException("Preview supports 256 parts");
        var visual=PatApi.visual(rig);
        for (String input : inputs) {
            var pair=input.split("=",2);
            if (pair.length!=2) throw new IllegalArgumentException("Expected name=value");
            visual.set(pair[0],Double.parseDouble(pair[1]));
        }
        var models=new StringJoiner(",","{","}");
        var loaded=new HashSet<PatAssets.Key>();
        int bytes=0;
        for (var key:rig.models().values()) {
            if (!loaded.add(key)) continue;
            var ns=base.getParent().resolve(key.namespace());
            var path=ns.resolve("models").resolve(key.path()+".patm");
            if (!Files.isRegularFile(path)) continue;
            if (!path.toRealPath().startsWith(base.getParent().toRealPath()))
                throw new IOException("Model outside assets: "+path);
            var json=PatModel.compile(PatSource.read(path,ns));
            if ((bytes+=json.length())>4*1024*1024) throw new IOException("Preview model data exceeds 4 MiB");
            models.add("\""+key+"\":"+json.replace("<","\\u003c"));
        }
        var frames=new StringJoiner(",","[","]");
        for (int tick=0;tick<=120;tick++) {
            var parts=new StringJoiner(",","[","]");
            for (var e:visual.frame(Affine.IDENTITY,tick).parts().entrySet()) {
                var m=e.getValue().transform();
                var matrix=Arrays.toString(new double[]{m.m00(),m.m01(),m.m02(),m.m03(),
                        m.m10(),m.m11(),m.m12(),m.m13(),m.m20(),m.m21(),m.m22(),m.m23()});
                var key=rig.models().get(e.getKey());
                parts.add("[\""+e.getKey()+"\","+(key==null?"null":"\""+key+"\"")+","+matrix+","
                        +e.getValue().rgb()+","+e.getValue().emission()+"]");
            }
            frames.add(parts.toString());
        }
        return PAGE.replace("@MODELS@",models.toString()).replace("@FRAMES@",frames.toString());
    }

    private static final String PAGE = """
        <!doctype html><html lang="en"><meta charset="utf-8"><title>PAT · Motion preview</title>
        <style>
        body{margin:0;background:#101821;color:#e3edf7;font:15px system-ui}
        header,footer{display:flex;align-items:center;gap:20px;margin:18px 4vw}
        b{color:#60e2c0;letter-spacing:2px}small{color:#abbaca}
        canvas{background:#172331;width:100%;height:68vh;cursor:grab;touch-action:none}
        input{flex:1;accent-color:#60e2c0}button{background:#60e2c0;color:#102031;border:0;padding:9px 16px;border-radius:6px}
        </style>
        <header><b>PAT 1.1</b> Motion preview <small>Drag to orbit · Scroll to zoom</small></header>
        <canvas></canvas><footer><button>Pause</button><input type="range" min="0" max="120" value="0">
        <output></output></footer><footer><small>Geometry only · Orange = item anchor · Pink = unavailable model</small><span></span></footer>
        <script>
        const models=@MODELS@, frames=@FRAMES@;
        const el=s=>document.querySelector(s), canvas=el('canvas'), ctx=canvas.getContext('2d'), slider=el('input');
        let yaw=.65,pitch=.52,zoom=1,playing=true,last=0;
        const rot=(x,y,a)=>[x*Math.cos(a)-y*Math.sin(a),x*Math.sin(a)+y*Math.cos(a)];
        function project(p){
          let [x,y,z]=p.map(v=>v-8);
          [x,z]=rot(x,z,yaw); [y,z]=rot(y,z,-pitch);
          return [x,-y,z];
        }
        function draw(){
          const w=canvas.width=canvas.clientWidth*devicePixelRatio,h=canvas.height=canvas.clientHeight*devicePixelRatio;
          const mag=Math.min(w,h)*zoom/31;
          ctx.translate(w/2,h/2);ctx.scale(mag,mag);ctx.lineWidth=1/mag;
          function path(points){
            ctx.beginPath();for(const [x,y] of points)ctx.lineTo(x,y);
          }
          ctx.strokeStyle='#314151';
          for(let i=-16;i<=32;i+=4){
            path([project([i,0,-16]),project([i,0,32])]);ctx.stroke();
            path([project([-16,0,i]),project([32,0,i])]);ctx.stroke();
          }
          let faces=[];
          const parts=frames[+slider.value];
          for(let [name,id,m,color,light] of parts){
            let boxes=models[id]?.elements;
            if(!boxes){color=id===null?0xffab48:0xf481b6;boxes=[{from:[-2,-2,-2],to:[2,2,2]}]}
            for(const box of boxes){
              const points=Array.from({length:8},(_,i)=>{
                let p=box.from.map((v,k)=>(i>>k)&1?box.to[k]:v);
                let r=box.rotation;
                if(r){
                  let k='xyz'.indexOf(r.axis),a=(k+1)%3,b=(k+2)%3,t=r.angle*Math.PI/180;
                  let [x,y]=rot(p[a]-r.origin[a],p[b]-r.origin[b],t);
                  let s=r.rescale?1/Math.cos(t):1;
                  p[a]=r.origin[a]+x*s;p[b]=r.origin[b]+y*s;
                }
                return project([0,4,8].map(j=>m[j]*p[0]+m[j+1]*p[1]+m[j+2]*p[2]+m[j+3]));
              });
              [[0,1,3,2],[4,5,7,6],[0,2,6,4],[1,3,7,5],[0,1,5,4],[2,3,7,6]].forEach((indices,k)=>{
                const poly=indices.map(i=>points[i]),f=[.6,.79,.64,.74,.5,.95][k]+light/85;
                const rgb=[16,8,0].map(shift=>Math.round(((color>>shift)&255)*f));
                faces.push({poly,z:poly.reduce((n,p)=>n+p[2],0),fill:'rgb('+rgb.join(',')+')'});
              });
            }
          }
          ctx.strokeStyle='#111b28';
          for(let face of faces.sort((a,b)=>a.z-b.z)){
            path(face.poly);ctx.closePath();ctx.fillStyle=face.fill;ctx.fill();ctx.stroke();
          }
          el('output').value='Tick '+slider.value+' / 120';
          el('span').textContent=parts.map(p=>p[0]).join(' · ');
        }
        function toggle(on){playing=on;el('button').textContent=on?'Pause':'Play'}
        el('button').onclick=()=>toggle(!playing);slider.oninput=()=>{toggle(false);draw()};
        canvas.onpointermove=e=>{if(e.buttons){yaw+=e.movementX*.01;pitch+=e.movementY*.01;draw()}};
        canvas.onwheel=e=>{e.preventDefault();zoom=Math.max(.08,Math.min(10,zoom*Math.exp(-e.deltaY*.001)));draw()};
        window.onresize=draw;
        function tick(now){if(playing&&now-last>=50){slider.value=(+slider.value+1)%121;last=now;draw()}requestAnimationFrame(tick)}
        draw();requestAnimationFrame(tick);
        </script></html>
        """;
}
