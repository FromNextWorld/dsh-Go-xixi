package io.xixi.go447.local;

import java.io.IOException;
import static io.xixi.go447.local.BowlJson.require;

/** The narrow screen profile: one baseline scan, no side data or restarts.
 * Parse all Huffman blocks to avoid Android decoders' tolerance of truncated streams.
 * No pixel buffer, bitmap cache, content provider or attachment is involved. */
final class ScreenJpeg {
    static final int MAX=40960;
    private final byte[] a;
    private int p, bits, current, h, v;
    private boolean jfif, frame;
    private final boolean[] quant=new boolean[4];
    private final int[] qt=new int[3],dc=new int[3],ac=new int[3];
    private final Table[] tables=new Table[4];
    private ScreenJpeg(byte[] b){a=b;}
    static void verify(byte[] jpeg)throws IOException{
        require(jpeg!=null&&jpeg.length<=MAX);
        new ScreenJpeg(jpeg).parse();
    }
    private int read()throws IOException{require(p<a.length);return a[p++]&255;}
    private int word()throws IOException{return (read()<<8)|read();}
    private int bit()throws IOException{
        if(bits==0){current=read();if(current==255)require(read()==0);bits=8;}
        return (current>>--bits)&1;
    }
    private void skip(int n)throws IOException{while(n-->0)bit();}
    private final class Table {
        final int[] offsets=new int[17],end=new int[17];
        final int start;
        Table(boolean isAC)throws IOException{
            int code=0,n=0;
            for(int i=1;i<=16;i++){
                int count=read();offsets[i]=n-code;code+=count;end[i]=code;
                require(code<(1<<i));code<<=1;n+=count;
            }
            start=p;require(n>0&&n<=256);
            boolean[] seen=new boolean[256];
            for(int j=0;j<n;j++){
                int s=read();require(!seen[s]);seen[s]=true;
                if(!isAC)require(s<=11);
                else require(s==0||s==240||((s&15)>0&&(s&15)<=10));
            }
        }
        int symbol()throws IOException{
            int c=0;
            for(int i=1;i<=16;i++){
                c=(c<<1)|bit();
                if(c<end[i])return a[start+offsets[i]+c]&255;
            }
            throw new IOException("jpeg");
        }
    }
    private void block(int component)throws IOException{
        skip(tables[dc[component]].symbol());
        int k=1;
        while(k<64){
            int s=tables[ac[component]].symbol();
            if(s==0)return;
            k+=(s>>4)+1;require(k<=64);skip(s&15);
        }
    }
    private void scan(int length)throws IOException{
        require(frame&&length==12&&read()==3);
        for(int i=0;i<3;i++){
            require(read()==i+1&&quant[qt[i]]);
            int n=read();dc[i]=n>>4;ac[i]=2+(n&15);
            require(dc[i]<=1&&ac[i]<=3&&tables[dc[i]]!=null&&tables[ac[i]]!=null);
        }
        require(read()==0&&read()==63&&read()==0);
        int count=(512/(8*h))*(288/(8*v));
        for(int i=0;i<count;i++){
            for(int j=0;j<h*v;j++)block(0);
            block(1);block(2);
        }
        while(bits!=0)require(bit()==1);
        require(word()==0xffd9&&p==a.length);
    }
    private void parse()throws IOException{
        require(word()==0xffd8);
        while(p<a.length){
            require(read()==255);
            int tag=read(),n=word(),end=p+n-2;
            require(n>2&&end<=a.length);
            switch(tag){
                case 0xe0:
                    require(!jfif&&p==6&&n==16&&word()==0x4a46&&word()==0x4946&&read()==0);
                    require(read()==1&&read()<=2&&read()<=2);word();word();require(word()==0);
                    jfif=true;break;
                case 0xdb:
                    while(p<end){
                        int id=read();require(id<4&&!quant[id]);quant[id]=true;
                        for(int i=0;i<64;i++)require(read()>0);
                    }
                    break;
                case 0xc0:
                    require(!frame&&n==17&&read()==8&&word()==288&&word()==512&&read()==3);
                    for(int i=0;i<3;i++){
                        require(read()==i+1);
                        int sample=read();qt[i]=read();require(qt[i]<4);
                        if(i==0){
                            require(sample==0x11||sample==0x12||sample==0x21||sample==0x22);
                            h=sample>>4;v=sample&15;
                        }else require(sample==0x11);
                    }
                    frame=true;break;
                case 0xc4:
                    while(p<end){
                        int kind=read();require((kind&0xee)==0);
                        int index=(kind>>4)*2+(kind&1);
                        require(tables[index]==null);tables[index]=new Table(index>1);
                    }
                    break;
                case 0xda:scan(n);return;
                default:throw new IOException("jpeg");
            }
            require(p==end);
        }
        throw new IOException("jpeg");
    }
}
