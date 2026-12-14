package pat;

import java.io.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;

/** Optional, bounded disk cache. Cache data are disposable, never required for correctness. */
final class PatCache {
    private static final int MAGIC=0x50415433;
    static final int MAX_ENTRY=24*1024*1024;
    private final Path directory;
    private final long capacity;
    PatCache(Path directory,long capacity){this.directory=directory.toAbsolutePath().normalize();this.capacity=capacity;}
    private Path file(String hash){return directory.resolve(hash+".bin");}
    static byte[] digest(byte[] bytes){try{return MessageDigest.getInstance("SHA-256").digest(bytes);}catch(NoSuchAlgorithmException e){throw new AssertionError(e);}}
    private boolean ready() throws IOException {
        if(capacity<=0||Files.isSymbolicLink(directory))return false;
        Files.createDirectories(directory);return Files.isDirectory(directory,LinkOption.NOFOLLOW_LINKS);
    }
    byte[] get(String hash){
        try{
            if(!ready())return null;Path path=file(hash);
            if(!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)||Files.size(path)>MAX_ENTRY+40L)return null;
            try(var in=new DataInputStream(Files.newInputStream(path,LinkOption.NOFOLLOW_LINKS))){
                if(in.readInt()!=MAGIC)return null;int n=in.readInt();if(n<0||n>MAX_ENTRY)return null;
                byte[] checksum=in.readNBytes(32),bytes=in.readNBytes(n);
                if(bytes.length!=n||in.read()!=-1||!MessageDigest.isEqual(checksum,digest(bytes)))return null;
                try{Files.setLastModifiedTime(path,java.nio.file.attribute.FileTime.fromMillis(System.currentTimeMillis()));}catch(IOException ignored){}
                return bytes;
            }
        }catch(IOException|RuntimeException e){return null;}
    }
    void put(String hash,byte[] bytes){
        if(bytes.length>MAX_ENTRY||bytes.length+40L>capacity)return;
        Path temp=null;
        try{
            if(!ready())return;temp=Files.createTempFile(directory,"pat-",".tmp");
            try(var out=new DataOutputStream(Files.newOutputStream(temp))){out.writeInt(MAGIC);out.writeInt(bytes.length);out.write(digest(bytes));out.write(bytes);}
            try{Files.move(temp,file(hash),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
            catch(AtomicMoveNotSupportedException e){Files.move(temp,file(hash),StandardCopyOption.REPLACE_EXISTING);}
        }catch(IOException|RuntimeException ignored){}finally{if(temp!=null)try{Files.deleteIfExists(temp);}catch(IOException ignored){}}
    }
    void prune(){
        try{
            if(!ready())return;
            record Entry(Path path,long time,long size){}
            var entries=new ArrayList<Entry>();long total=0;
            try(var stream=Files.newDirectoryStream(directory,"*.bin")){
                for(Path p:stream){if(!p.getFileName().toString().matches("[0-9a-f]{64}\\.bin")||!Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS))continue;long size=Files.size(p);entries.add(new Entry(p,Files.getLastModifiedTime(p,LinkOption.NOFOLLOW_LINKS).toMillis(),size));total+=size;}
            }
            entries.sort(Comparator.comparingLong(Entry::time).thenComparing(e->e.path.toString()));int count=entries.size();
            for(Entry entry:entries){if(total<=capacity&&count<=16384)break;Files.deleteIfExists(entry.path);total-=entry.size;count--;}
        }catch(IOException|RuntimeException ignored){}
    }
}
