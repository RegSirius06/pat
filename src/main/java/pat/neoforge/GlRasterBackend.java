package pat.neoforge;

import org.lwjgl.opengl.GL;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import pat.PatImage;
import pat.PatRaster;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.lwjgl.opengl.GL43C.*;

/** Optional OpenGL 4.3 compute rasterizer. Only runs on a thread owning an existing GL context.
 * No Minecraft render state is retained; no GL calls are made from a background worker.
 */
final class GlRasterBackend implements PatRaster.Backend, AutoCloseable {
    private static final Logger LOG=LoggerFactory.getLogger("PAT");
    private static final long MAX_GPU_TESTS=16_000_000L;
    private final String mode;
    private final boolean verifyEvery=Boolean.getBoolean("pat.verifyGpu");
    private int program;
    private long context;
    private boolean disabled,verified,warned;
    private int gpu,cpu;

    GlRasterBackend(String mode){this.mode=mode;}
    int gpuImages(){return gpu;}
    int cpuImages(){return cpu;}

    @Override public PatImage render(int width,int height,int background,List<PatRaster.Rect> commands){
        long work=(long)width*height*Math.max(1,commands.size());
        if(disabled||mode.equals("cpu")||work>MAX_GPU_TESTS||commands.isEmpty()||mode.equals("auto")&&work<32_768){return cpu(width,height,background,commands);}
        try{
            long current=GLFW.glfwGetCurrentContext();
            if(current==0||!GL.getCapabilities().OpenGL43){
                if(!warned){LOG.info("PAT: no current OpenGL 4.3 context; using CPU");warned=true;}
                return cpu(width,height,background,commands);
            }
            if(context!=0&&context!=current){disabled=true;LOG.warn("PAT: GL context changed during reload; using CPU");return cpu(width,height,background,commands);}
            context=current;
            if(program==0){program=createProgram();LOG.info("PAT: compute shader compiled on {}",glGetString(GL_RENDERER));}
            PatImage image=dispatch(width,height,background,commands);
            if(!verified||verifyEvery){
                PatImage reference=PatRaster.CPU.render(width,height,background,commands);
                if(!reference.equals(image))throw new IllegalStateException("GPU raster differs from CPU reference");
                verified=true;
            }
            gpu++;
            return image;
        }catch(RuntimeException|LinkageError failure){
            disabled=true;LOG.warn("PAT compute backend unavailable; falling back to CPU",failure);
            return cpu(width,height,background,commands);
        }
    }
    private PatImage cpu(int width,int height,int background,List<PatRaster.Rect> commands){cpu++;return PatRaster.CPU.render(width,height,background,commands);}
    private static int createProgram(){
        String source;
        try(var stream=GlRasterBackend.class.getResourceAsStream("/pat/shaders/raster.comp")){
            if(stream==null)throw new IOException("missing raster.comp");source=new String(stream.readAllBytes(),StandardCharsets.UTF_8);
        }catch(IOException e){throw new IllegalStateException(e);}
        int shader=glCreateShader(GL_COMPUTE_SHADER);int result=0;
        try{
            glShaderSource(shader,source);glCompileShader(shader);
            if(glGetShaderi(shader,GL_COMPILE_STATUS)==GL_FALSE)throw new IllegalStateException(glGetShaderInfoLog(shader));
            result=glCreateProgram();glAttachShader(result,shader);glLinkProgram(result);
            if(glGetProgrami(result,GL_LINK_STATUS)==GL_FALSE)throw new IllegalStateException(glGetProgramInfoLog(result));
            return result;
        }catch(RuntimeException|LinkageError e){if(result!=0)glDeleteProgram(result);throw e;}finally{glDeleteShader(shader);}
    }
    private PatImage dispatch(int width,int height,int background,List<PatRaster.Rect> commands){
        int previousProgram=glGetInteger(GL_CURRENT_PROGRAM),previousBuffer=glGetInteger(GL_SHADER_STORAGE_BUFFER_BINDING);
        // Do not commandeer slots used by other renderers. Only borrow empty slots.
        int slot0=-1,slot1=-1;
        int slots=glGetInteger(GL_MAX_SHADER_STORAGE_BUFFER_BINDINGS);
        for(int i=0;i<slots;i++)if(glGetIntegeri(GL_SHADER_STORAGE_BUFFER_BINDING,i)==0){if(slot0<0)slot0=i;else{slot1=i;break;}}
        if(slot1<0)throw new IllegalStateException("no two free shader storage bindings");
        int[] data=new int[commands.size()*5];int n=0;
        for(var r:commands){data[n++]=r.x0();data[n++]=r.y0();data[n++]=r.x1();data[n++]=r.y1();data[n++]=r.argb();}
        int a=0,b=0;
        try{
            a=glGenBuffers();b=glGenBuffers();
            if(a==0||b==0)throw new IllegalStateException("failed to allocate GL buffers");
            glBindBuffer(GL_SHADER_STORAGE_BUFFER,a);glBufferData(GL_SHADER_STORAGE_BUFFER,data,GL_STREAM_DRAW);glBindBufferBase(GL_SHADER_STORAGE_BUFFER,slot0,a);
            glBindBuffer(GL_SHADER_STORAGE_BUFFER,b);glBufferData(GL_SHADER_STORAGE_BUFFER,(long)width*height*4,GL_STREAM_READ);glBindBufferBase(GL_SHADER_STORAGE_BUFFER,slot1,b);
            glShaderStorageBlockBinding(program,glGetProgramResourceIndex(program,GL_SHADER_STORAGE_BLOCK,"Commands"),slot0);
            glShaderStorageBlockBinding(program,glGetProgramResourceIndex(program,GL_SHADER_STORAGE_BLOCK,"Pixels"),slot1);
            glUseProgram(program);
            glUniform1i(glGetUniformLocation(program,"width"),width);glUniform1i(glGetUniformLocation(program,"height"),height);
            glUniform1i(glGetUniformLocation(program,"count"),commands.size());glUniform1ui(glGetUniformLocation(program,"background"),background);
            glDispatchCompute((width+7)/8,(height+7)/8,1);
            glMemoryBarrier(GL_BUFFER_UPDATE_BARRIER_BIT|GL_SHADER_STORAGE_BARRIER_BIT);
            int[] pixels=new int[width*height];glGetBufferSubData(GL_SHADER_STORAGE_BUFFER,0,pixels);
            int error=glGetError();
            if(error!=GL_NO_ERROR)throw new IllegalStateException("OpenGL error during compute/readback: 0x"+Integer.toHexString(error));
            return new PatImage(width,height,pixels);
        }finally{
            glUseProgram(previousProgram);glBindBufferBase(GL_SHADER_STORAGE_BUFFER,slot0,0);glBindBufferBase(GL_SHADER_STORAGE_BUFFER,slot1,0);glBindBuffer(GL_SHADER_STORAGE_BUFFER,previousBuffer);
            if(a!=0)glDeleteBuffers(a);if(b!=0)glDeleteBuffers(b);
        }
    }
    @Override public void close(){
        if(program!=0){
            try{if(GLFW.glfwGetCurrentContext()==context)glDeleteProgram(program);}
            catch(RuntimeException|LinkageError failure){LOG.warn("PAT: compute program cleanup failed",failure);}
            finally{program=0;}
        }
    }
}
