package local.roaddeck;

import android.graphics.SurfaceTexture;
import android.opengl.*;
import android.os.Handler;
import android.os.HandlerThread;
import android.view.Surface;
import java.nio.*;
import static android.opengl.EGL14.*;
import static android.opengl.GLES20.*;

/** External texture -> PXC encoder. Each source owns a separate renderer and input surface. */
final class CarPlusRenderer {
    private EGLDisplay display=EGL_NO_DISPLAY;
    private EGLContext context=EGL_NO_CONTEXT;
    private EGLSurface window=EGL_NO_SURFACE;
    private EGLConfig config;
    private SurfaceTexture texture;
    private Surface input;
    private HandlerThread events;
    private int program,position,transform;
    private int notice,noticePosition,noticeTexture;
    private final float[] matrix=new float[16];
    private final FloatBuffer quad=ByteBuffer.allocateDirect(32).order(ByteOrder.nativeOrder()).asFloatBuffer();

    private static void require(boolean ok){if(!ok)throw new IllegalStateException("Car+ renderer");}
    Surface create(Runnable ready){
        quad.put(new float[]{-1,-1,1,-1,-1,1,1,1}).rewind();
        display=eglGetDisplay(EGL_DEFAULT_DISPLAY);
        require(display!=EGL_NO_DISPLAY&&eglInitialize(display,null,0,null,0));
        int[] options={EGL_RED_SIZE,8,EGL_GREEN_SIZE,8,EGL_BLUE_SIZE,8,EGL_RENDERABLE_TYPE,
            EGL_OPENGL_ES2_BIT,EGL_SURFACE_TYPE,EGL_WINDOW_BIT,0x3142,1,EGL_NONE};
        EGLConfig[] candidates=new EGLConfig[1];
        int[] count=new int[1];
        require(eglChooseConfig(display,options,0,candidates,0,1,count,0)&&count[0]>0);
        config=candidates[0];
        context=eglCreateContext(display,config,EGL_NO_CONTEXT,new int[]{EGL_CONTEXT_CLIENT_VERSION,2,EGL_NONE},0);
        require(context!=EGL_NO_CONTEXT);
        events=new HandlerThread("RoadDeck-CarPlus-frames");events.start();
        texture=new SurfaceTexture(false);
        texture.setOnFrameAvailableListener(t->ready.run(),new Handler(events.getLooper()));
        input=new Surface(texture);
        return input;
    }
    void bufferSize(int width,int height){texture.setDefaultBufferSize(width,height);}
    private int shader(int type,String code){
        int id=glCreateShader(type);
        glShaderSource(id,code);glCompileShader(id);
        int[] status=new int[1];glGetShaderiv(id,GL_COMPILE_STATUS,status,0);
        require(status[0]!=0);
        return id;
    }
    void attach(Surface encoder){
        window=eglCreateWindowSurface(display,config,encoder,new int[]{EGL_NONE},0);
        require(window!=EGL_NO_SURFACE&&eglMakeCurrent(display,window,window,context));
        if(program!=0)return;
        int[] ids=new int[1];glGenTextures(1,ids,0);
        texture.attachToGLContext(ids[0]);
        int target=GLES11Ext.GL_TEXTURE_EXTERNAL_OES;
        glBindTexture(target,ids[0]);
        glTexParameteri(target,GL_TEXTURE_MAG_FILTER,GL_LINEAR);
        glTexParameteri(target,GL_TEXTURE_MIN_FILTER,GL_LINEAR);
        glTexParameteri(target,GL_TEXTURE_WRAP_S,GL_CLAMP_TO_EDGE);
        glTexParameteri(target,GL_TEXTURE_WRAP_T,GL_CLAMP_TO_EDGE);
        int vert=shader(GL_VERTEX_SHADER,"attribute vec2 pos;uniform mat4 uv;varying vec2 v;"+
            "void main(){gl_Position=vec4(pos,0.,1.);v=(uv*vec4(pos*0.5+0.5,0.,1.)).xy;}");
        int frag=shader(GL_FRAGMENT_SHADER,"#extension GL_OES_EGL_image_external : require\n"+
            "precision mediump float;varying vec2 v;uniform samplerExternalOES frame;"+
            "void main(){gl_FragColor=texture2D(frame,v);}");
        program=glCreateProgram();glAttachShader(program,vert);glAttachShader(program,frag);
        glLinkProgram(program);glDeleteShader(vert);glDeleteShader(frag);
        glGetProgramiv(program,GL_LINK_STATUS,ids,0);require(ids[0]!=0);
        position=glGetAttribLocation(program,"pos");transform=glGetUniformLocation(program,"uv");
        glUseProgram(program);
        glUniform1i(glGetUniformLocation(program,"frame"),0);
    }
    void draw(boolean update,int sourceWidth,int sourceHeight,int w,int h){
        if(update){texture.updateTexImage();texture.getTransformMatrix(matrix);}
        int width=CastSize.span(sourceWidth,sourceHeight,w,h);
        int height=CastSize.span(sourceHeight,sourceWidth,h,w);
        glClearColor(0,0,0,1);glClear(GL_COLOR_BUFFER_BIT);
        glViewport((w-width)/2,(h-height)/2,width,height);
        glUseProgram(program);
        glEnableVertexAttribArray(position);glVertexAttribPointer(position,2,GL_FLOAT,false,0,quad);
        glUniformMatrix4fv(transform,1,false,matrix,0);
        present();
    }
    // Never show a frozen turn instruction as current. Upload the notice only
    // once per EGL context, and retain the external texture for recovery.
    void waiting(int w,int h){
        if(notice==0){
            int vert=shader(GL_VERTEX_SHADER,"attribute vec2 pos;varying vec2 uv;"+
                "void main(){gl_Position=vec4(pos,0.,1.);uv=vec2(pos.x,-pos.y)*0.5+0.5;}");
            int frag=shader(GL_FRAGMENT_SHADER,"precision mediump float;varying vec2 uv;"+
                "uniform sampler2D card;void main(){gl_FragColor=texture2D(card,uv);}");
            notice=glCreateProgram();glAttachShader(notice,vert);glAttachShader(notice,frag);
            glLinkProgram(notice);glDeleteShader(vert);glDeleteShader(frag);
            int[] ids=new int[1];glGetProgramiv(notice,GL_LINK_STATUS,ids,0);require(ids[0]!=0);
            noticePosition=glGetAttribLocation(notice,"pos");
            glGenTextures(1,ids,0);noticeTexture=ids[0];
            glBindTexture(GL_TEXTURE_2D,noticeTexture);
            glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_LINEAR);
            glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_LINEAR);
            glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_S,GL_CLAMP_TO_EDGE);
            glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_T,GL_CLAMP_TO_EDGE);
            android.graphics.Bitmap card=android.graphics.Bitmap.createBitmap(640,144,android.graphics.Bitmap.Config.ARGB_8888);
            android.graphics.Canvas canvas=new android.graphics.Canvas(card);
            android.graphics.Paint text=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            canvas.drawColor(0xff10151d);
            text.setTextAlign(android.graphics.Paint.Align.CENTER);
            text.setColor(0xffffca72);text.setTextSize(36);
            canvas.drawText("车联画面暂停更新",320,60,text);
            text.setColor(0xffd5dbe3);text.setTextSize(24);
            canvas.drawText("等待画面恢复，五键已暂停",320,111,text);
            GLUtils.texImage2D(GL_TEXTURE_2D,0,card,0);card.recycle();
        }
        glUseProgram(notice);
        glBindTexture(GL_TEXTURE_2D,noticeTexture);
        glClearColor(16/255f,21/255f,29/255f,1);glClear(GL_COLOR_BUFFER_BIT);
        int width=Math.min(w,640),height=Math.min(h,144);
        int x=CastSize.span(640,144,width,height),y=CastSize.span(144,640,height,width);
        glViewport((w-x)/2,(h-y)/2,x,y);
        glEnableVertexAttribArray(noticePosition);
        glVertexAttribPointer(noticePosition,2,GL_FLOAT,false,0,quad);
        present();
    }
    private void present(){
        glDrawArrays(GL_TRIANGLE_STRIP,0,4);
        require(glGetError()==GL_NO_ERROR);
        EGLExt.eglPresentationTimeANDROID(display,window,System.nanoTime());
        require(eglSwapBuffers(display,window));
    }
    void detach(){
        if(window==EGL_NO_SURFACE)return;
        eglMakeCurrent(display,EGL_NO_SURFACE,EGL_NO_SURFACE,EGL_NO_CONTEXT);
        eglDestroySurface(display,window);window=EGL_NO_SURFACE;
    }
    void release(){
        detach();
        if(input!=null)input.release();
        if(texture!=null)texture.release();
        if(events!=null)events.quitSafely();
        if(context!=EGL_NO_CONTEXT)eglDestroyContext(display,context);
        if(display!=EGL_NO_DISPLAY){eglReleaseThread();eglTerminate(display);}
    }
}
