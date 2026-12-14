#!/usr/bin/env python3
"""Exercise the *actual* GLSL on a surfaceless EGL OpenGL 4.3 context (Linux).
No Python packages needed. Can use a hardware EGL driver or Mesa software.
Not a test of the Java/LWJGL integration.
"""
import ctypes as C
import ctypes.util
import os
import random
from pathlib import Path

os.environ.setdefault('EGL_PLATFORM', 'surfaceless')
I, U, P, L = C.c_int, C.c_uint, C.c_void_p, C.c_ssize_t
E = C.CDLL(ctypes.util.find_library('EGL') or 'libEGL.so.1')
def bind(lib, name, result, *args):
    f = getattr(lib, name); f.restype = result; f.argtypes = args; return f
getdisplay = bind(E,'eglGetDisplay',P,P)
init=bind(E,'eglInitialize',U,P,C.POINTER(I),C.POINTER(I))
api=bind(E,'eglBindAPI',U,U)
choose=bind(E,'eglChooseConfig',U,P,C.POINTER(I),C.POINTER(P),I,C.POINTER(I))
context=bind(E,'eglCreateContext',P,P,P,P,C.POINTER(I))
pbuffer=bind(E,'eglCreatePbufferSurface',P,P,P,C.POINTER(I))
current=bind(E,'eglMakeCurrent',U,P,P,P,P)
proc=bind(E,'eglGetProcAddress',P,C.c_char_p)
error=bind(E,'eglGetError',I)
def check(b, msg):
    if not b: raise RuntimeError(f'{msg}: EGL 0x{error():x}')
def arr(*x):return (I*len(x))(*x)
d=getdisplay(None); major=I();minor=I();check(d and init(d,C.byref(major),C.byref(minor)),'eglInitialize')
check(api(0x30A2),'eglBindAPI OpenGL')
config=P(); count=I()
check(choose(d,arr(0x3033,1,0x3040,8,0x3038),C.byref(config),1,C.byref(count)) and count.value,'eglChooseConfig')
c=context(d,config,None,arr(0x3098,4,0x30FB,3,0x30FD,1,0x3038));check(c,'eglCreateContext')
s=pbuffer(d,config,arr(0x3057,1,0x3056,1,0x3038));check(s,'eglCreatePbufferSurface')
check(current(d,s,s,c),'eglMakeCurrent')
def gl(name,result,*args):
    p=proc(name.encode());check(p,name);return C.CFUNCTYPE(result,*args)(p)
getstr=gl('glGetString',C.c_char_p,U)
create=gl('glCreateShader',U,U);source=gl('glShaderSource',None,U,I,C.POINTER(C.c_char_p),P)
compile_=gl('glCompileShader',None,U);shaderiv=gl('glGetShaderiv',None,U,U,C.POINTER(I))
shaderlog=gl('glGetShaderInfoLog',None,U,I,P,P)
createprog=gl('glCreateProgram',U);attach=gl('glAttachShader',None,U,U);link=gl('glLinkProgram',None,U)
progiv=gl('glGetProgramiv',None,U,U,C.POINTER(I));proglog=gl('glGetProgramInfoLog',None,U,I,P,P)
use=gl('glUseProgram',None,U);getloc=gl('glGetUniformLocation',I,U,C.c_char_p)
ui=gl('glUniform1i',None,I,I);uu=gl('glUniform1ui',None,I,U)
gen=gl('glGenBuffers',None,I,C.POINTER(U));bindbuf=gl('glBindBuffer',None,U,U)
bufdata=gl('glBufferData',None,U,L,P,U);bindbase=gl('glBindBufferBase',None,U,U,U)
dispatch=gl('glDispatchCompute',None,U,U,U);barrier=gl('glMemoryBarrier',None,U)
read=gl('glGetBufferSubData',None,U,L,L,P);glerror=gl('glGetError',U)
delete=gl('glDeleteBuffers',None,I,C.POINTER(U));delshader=gl('glDeleteShader',None,U);delprogram=gl('glDeleteProgram',None,U)
resourceindex=gl('glGetProgramResourceIndex',U,U,U,C.c_char_p);blockbinding=gl('glShaderStorageBlockBinding',None,U,U,U)
print('OpenGL renderer:',getstr(0x1F01).decode(),'version:',getstr(0x1F02).decode())
shader=create(0x91B9);text=(Path(__file__).resolve().parents[1]/'src/main/resources/pat/shaders/raster.comp').read_bytes();src=C.c_char_p(text)
source(shader,1,C.byref(src),None);compile_(shader);status=I();shaderiv(shader,0x8B81,C.byref(status))
if not status.value:
    log=C.create_string_buffer(8192);shaderlog(shader,len(log),None,log);raise RuntimeError(log.value.decode())
program=createprog();attach(program,shader);link(program);progiv(program,0x8B82,C.byref(status))
if not status.value:
    log=C.create_string_buffer(8192);proglog(program,len(log),None,log);raise RuntimeError(log.value.decode())
use(program)
# Exercise remapping exactly as in the Java backend (nondefault storage bindings).
blockbinding(program,resourceindex(program,0x92E6,b'Commands'),2)
blockbinding(program,resourceindex(program,0x92E6,b'Pixels'),3)
rng=random.Random(741)
for test in range(120):
    w,h=rng.randint(1,64),rng.randint(1,64);bg=rng.getrandbits(32);cmd=[];expected=[bg]*(w*h)
    for _ in range(rng.randint(0,200)):
        x,u=sorted((rng.randrange(w),rng.randrange(w)));y,v=sorted((rng.randrange(h),rng.randrange(h)));color=rng.choice([0,0x00ff4455,0x80aabbcc,rng.getrandbits(32)])
        cmd.extend((x,y,u,v,color))
        for yy in range(y,v+1):expected[yy*w+x:yy*w+u+1]=[color]*(u-x+1)
    buffers=(U*2)();gen(2,buffers);raw=(U*max(1,len(cmd)))(*cmd);out=(U*(w*h))()
    ssbo=0x90D2
    bindbuf(ssbo,buffers[0]);bufdata(ssbo,C.sizeof(raw),raw,0x88E0);bindbase(ssbo,2,buffers[0])
    bindbuf(ssbo,buffers[1]);bufdata(ssbo,C.sizeof(out),None,0x88E1);bindbase(ssbo,3,buffers[1])
    for key,value in [(b'width',w),(b'height',h),(b'count',len(cmd)//5)]:ui(getloc(program,key),value)
    uu(getloc(program,b'background'),bg);dispatch((w+7)//8,(h+7)//8,1);barrier(0x2000|0x0200)
    read(ssbo,0,C.sizeof(out),out)
    assert glerror()==0, 'OpenGL error'
    assert list(out)==expected, f'pixel mismatch on case {test}'
    delete(2,buffers)
use(0);delshader(shader);delprogram(program)
current(d,None,None,None)
bind(E,'eglDestroySurface',U,P,P)(d,s);bind(E,'eglDestroyContext',U,P,P)(d,c);bind(E,'eglTerminate',U,P)(d)
print('PASS: 120 randomized GLSL compute / CPU raster comparisons')
