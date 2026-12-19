package io.xixi.go447;
import static io.xixi.go447.DmWire.*;
import java.util.*;
import static io.xixi.go447.BowlJson.*;

/** Local manual images only. Re-encoded baseline JPEG, no EXIF, small enough for one encrypted frame. */
final class Picture {
    static final String CAP="jpeg-72k-v1", PREFIX="[图片 · 需新版查看] ";
    static final int LIMIT=73728, EDGE=960;
    static boolean mark(String text){return text!=null&&text.startsWith(PREFIX)&&text.length()==PREFIX.length()+44;}
    static int u(byte[] data,int pos){return data[pos]&255;}
    static int word(byte[] data,int pos){return (u(data,pos)<<8)+u(data,pos+1);}
    static byte[] decode(String data)throws Exception{
        require(data.length()<=LIMIT*4/3);
        byte[] bytes=raw(data);int end=bytes.length-2;
        require(end>=24&&word(bytes,0)==0xffd8&&word(bytes,end)==0xffd9);
        boolean frame=false,scan=false;
        for(int i=2;i+4<end;){
            require(u(bytes,i)==255);
            int tag=u(bytes,i+1);i+=2;
            int len=word(bytes,i);require(len>=2&&i+len<=end);
            // SOF0 only. No embedded EXIF, comments, profiles or thumbnails.
            require(tag==0xe0||tag==0xdb||tag==0xc0||tag==0xc4||tag==0xda||tag==0xdd);
            if(tag==0xe0)require(len==16&&word(bytes,i+2)==0x4a46&&word(bytes,i+4)==0x4946);
            if(tag==0xc0){
                require(!frame&&len==17&&u(bytes,i+2)==8&&u(bytes,i+7)==3);
                int w=word(bytes,i+5),h=word(bytes,i+3);
                require(w>0&&h>0&&w<=EDGE&&h<=EDGE);frame=true;
            }
            if(tag==0xda){require(frame&&len==12&&i+len<end);scan=true;
                for(int j=i+len;j<end;j++)if(u(bytes,j)==255){
                    int b=u(bytes,++j);require(b==0||b>=0xd0&&b<=0xd7);
                }
                break;
            }
            i+=len;
        }
        require(scan);return bytes;
    }
    static String compact(byte[] bytes)throws Exception{
        java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream();out.write(bytes,0,2);
        for(int i=2;i+4<bytes.length;){
            int tag=u(bytes,i+1),len=word(bytes,i+2);require(u(bytes,i)==255&&len>=2&&i+len+2<=bytes.length);
            if(tag==0xda){out.write(bytes,i,bytes.length-i);break;}
            if(tag!=0xfe&&(tag<0xe0||tag>0xef))out.write(bytes,i,len+2);
            i+=len+2;
        }
        String result=b64(out.toByteArray());decode(result);return result;
    }
    static String note(String b)throws Exception{return PREFIX+b64(sha(decode(b)));}
    static boolean item(Map<String,Object> row){
        return row!=null&&"manual".equals(row.get("kind"))&&mark((String)row.get("text"));
    }
}
