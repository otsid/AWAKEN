package local.roaddeck;

import java.io.*;
import java.net.*;
import java.util.concurrent.*;

/** One local CarLife attempt. Never switch hosts or repeat a failed identity exchange. */
final class CarChannels implements Closeable {
    private final int[] ports;
    private final Socket[] peers=new Socket[7];
    private volatile boolean closed;
    CarChannels(){this(new int[]{7240,8240,9240,9241,9242,9340,9440});}
    CarChannels(int[] ports){
        if(ports.length!=peers.length)throw new IllegalArgumentException();
        this.ports=ports.clone();
    }
    private synchronized void reserve(int index,Socket socket)throws IOException{
        if(closed){socket.close();throw new IOException("closed");}
        peers[index]=socket;
    }
    private synchronized void release(){
        for(int i=0;i<peers.length;i++){
            if(peers[i]!=null)try{peers[i].close();}catch(IOException ignored){}
            peers[i]=null;
        }
    }
    public synchronized void close(){closed=true;release();}
    private void connect(int index)throws IOException{
        Socket socket=new Socket();
        reserve(index,socket);
        try{
            socket.connect(new InetSocketAddress(InetAddress.getByAddress(new byte[]{127,0,0,1}),ports[index]),500);
            socket.setTcpNoDelay(true);
        }catch(IOException e){socket.close();throw e;}
    }
    private void initial(boolean deferred)throws Exception{
        long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(12);
        while(true){
            try{
                for(int i=0;i<(deferred?1:peers.length);i++)connect(i);
                return;
            }catch(IOException e){
                release();
                if(closed||System.nanoTime()>=end)throw e;
                Thread.sleep(250);
            }
        }
    }
    private void remaining()throws Exception{
        long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(6);
        for(int i=1;i<peers.length;i++){
            while(true){
                try{connect(i);break;}
                catch(ConnectException|SocketTimeoutException waiting){
                    if(closed||System.nanoTime()>=end)throw waiting;
                    Thread.sleep(80);
                }
            }
        }
    }
    interface Step {void run(Socket control)throws Exception;}
    Socket[] open(CarHost host,Step version,Step negotiate)throws Exception{
        FutureTask<Void> media=null;
        boolean complete=false;
        try{
            initial(host.deferred());
            Socket control;
            synchronized(this){
                if(closed)throw new IOException("closed");
                control=peers[0];
            }
            if(!host.deferred())Thread.sleep(120);
            if(closed)throw new IOException("closed");
            version.run(control);
            if(closed)throw new IOException("closed");
            if(host.deferred()){
                // CarWith may require command replies before opening the other listeners.
                media=new FutureTask<>(()->{
                    try{remaining();return null;}
                    catch(Exception failed){close();throw failed;}
                });
                new Thread(media,"RoadDeck-CarWith-media").start();
            }
            negotiate.run(control);
            if(media!=null)try{media.get(7,TimeUnit.SECONDS);}
            catch(ExecutionException|TimeoutException e){throw new IOException("media channels",e);}
            synchronized(this){
                if(closed)throw new IOException("closed");
                complete=true;
                return peers.clone();
            }
        }finally{
            if(!complete){
                close();
                if(media!=null)media.cancel(true);
            }
        }
    }
}
