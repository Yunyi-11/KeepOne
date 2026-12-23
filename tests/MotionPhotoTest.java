package com.may.phototidy;
import java.io.*;
import java.nio.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

public final class MotionPhotoTest {
  private static byte[] box(String type,byte[] payload){return ByteBuffer.allocate(8+payload.length).putInt(8+payload.length).put(type.getBytes(StandardCharsets.US_ASCII)).put(payload).array();}
  private static byte[] video() throws Exception {
    ByteArrayOutputStream out=new ByteArrayOutputStream();
    out.write(box("ftyp","isom0000isom".getBytes(StandardCharsets.US_ASCII)));
    out.write(box("moov",new byte[16]));out.write(box("mdat",new byte[180]));return out.toByteArray();
  }
  private static void check(boolean result,String label){if(!result)throw new AssertionError(label);System.out.println("PASS "+label);}
  public static void main(String[] args)throws Exception {
    File source=File.createTempFile("motion-test-",".jpg"),dest=File.createTempFile("clip-test-",".mp4");
    try {
      byte[] clip=video();
      for(int offset:new int[]{20,65530,65532,65534,65535,65536,131070}){
        byte[] file=new byte[offset+clip.length+18];file[0]=(byte)255;file[1]=(byte)216;
        System.arraycopy(clip,0,file,offset,clip.length);Arrays.fill(file,offset+clip.length,file.length,(byte)'X');Files.write(source.toPath(),file);
        MotionPhoto.Clip found=MotionPhoto.find(source);
        check(found!=null&&found.offset==offset&&found.length==clip.length,"embedded MP4 with trailer at "+offset);
        MotionPhoto.extract(source,found,dest);check(Arrays.equals(clip,Files.readAllBytes(dest.toPath())),"video extraction preserves bytes");
      }
      Files.write(source.toPath(),"JPEG image with random ftyp bytes".getBytes(StandardCharsets.US_ASCII));check(MotionPhoto.find(source)==null,"false marker is rejected");
      Files.write(source.toPath(),clip);check(MotionPhoto.find(source)==null,"standalone video is not motion photo");
      byte[] truncated=Arrays.copyOf(clip,clip.length-1),file=new byte[truncated.length+2];System.arraycopy(truncated,0,file,2,truncated.length);Files.write(source.toPath(),file);
      check(MotionPhoto.find(source)==null,"truncated media box is rejected");
    }finally{source.delete();dest.delete();}
  }
}
