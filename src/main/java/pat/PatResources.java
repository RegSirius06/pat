package pat;

import java.util.*;
import java.util.concurrent.*;
import java.util.function.*;

/** Lazy CPU-only asset preparation, coalesced by key. Each reload invalidates all pending completions. */
public final class PatResources<K,V> implements AutoCloseable {
    private final Map<K,CompletableFuture<V>> loading=new HashMap<>();
    private final Map<K,V> ready=new HashMap<>();
    private final Executor worker;
    private final Function<K,V> load;
    private boolean closed;
    public PatResources(Executor worker,Function<K,V> load){
        this.worker=Objects.requireNonNull(worker);
        this.load=Objects.requireNonNull(load);
    }
    public synchronized Optional<V> current(K key){return Optional.ofNullable(ready.get(key));}
    public synchronized CompletableFuture<V> request(K key){
        if(closed)throw new IllegalStateException("Closed resource pool");
        var task=loading.get(key);
        if(task!=null)return task.copy();
        var value=ready.get(key);
        if(value!=null)return CompletableFuture.completedFuture(value);
        return refresh(key);
    }
    public synchronized CompletableFuture<V> refresh(K key){
        if(closed)throw new IllegalStateException("Closed resource pool");
        var next=new CompletableFuture<V>();
        var old=loading.put(key,next);
        if(old!=null)old.cancel(false);
        try{
            worker.execute(()->{
                V result;
                try{result=Objects.requireNonNull(load.apply(key));}
                catch(Throwable ex){
                    synchronized(this){loading.remove(key,next);}
                    next.completeExceptionally(ex);return;
                }
                synchronized(this){
                    if(!loading.remove(key,next))return;
                    ready.put(key,result);
                }
                next.complete(result);
            });
        }catch(RejectedExecutionException ex){loading.remove(key,next);next.completeExceptionally(ex);}
        return next.copy();
    }
    public synchronized void clear(){
        var pending=List.copyOf(loading.values());loading.clear();ready.clear();
        pending.forEach(f->f.cancel(false));
    }
    @Override public synchronized void close(){closed=true;clear();}
}
