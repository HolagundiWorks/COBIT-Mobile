package local.dashboard;

import java.util.Arrays;

/** A QR code of a text (ISO/IEC 18004): bytes, error correction level M or L, versions 1 to 20. QrReader reads it. The same class is in both apps, so change it in both. */
final class Qr {
    /** Check bytes in a block and the blocks, by version, for M and for L. */
    static final int[][] CHECKS={{10,16,26,18,24,16,18,22,22,26,30,22,22,24,24,28,28,26,26,26},{7,10,15,20,26,18,20,24,30,18,20,24,26,30,22,24,28,30,28,28}}, BLOCKS={{1,1,1,2,2,4,4,4,5,5,5,8,9,9,10,10,11,13,14,16},{1,1,1,1,1,2,2,2,2,4,4,4,4,4,6,6,6,6,7,8}};
    /** Modules along a side, without the quiet zone of four that belongs around it. */ final int size;
    private final int version,level; private final boolean[][] dark,fixed;

    /** Throws if the text is too long for version 20. */
    static Qr of(String text) { return of(text,0); }
    /** With fewer and so larger modules, for where there is little room. It bears less damage. */
    static Qr small(String text) { return of(text,1); }
    private static Qr of(String text,int level) {
        byte[] bytes=text.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        for(int version=1;version<=20;version++) if(4+count(version)+8*bytes.length<=8*room(version,level)) return new Qr(version,level,bytes);
        throw new IllegalArgumentException("Too long for a QR code");
    }
    boolean dark(int x,int y) { return dark[y][x]; }

    static int count(int version) { return version<10?8:16; }
    /** Bytes in all, and those for data. */
    static int raw(int version) {
        int bits=(16*version+128)*version+64; if(version>=2) { int marks=version/7+2; bits-=(25*marks-10)*marks-55; if(version>=7) bits-=36; } return bits/8;
    }
    private static int room(int version,int level) { return raw(version)-CHECKS[level][version-1]*BLOCKS[level][version-1]; }
    /** Where the marks, the format and the version stand, and not data. */
    static boolean[][] fixed(int version) { return new Qr(version,0).fixed; }

    private Qr(int version,int level) { this.version=version; this.level=level; size=17+4*version; dark=new boolean[size][size]; fixed=new boolean[size][size]; frame(); }
    private Qr(int version,int level,byte[] bytes) {
        this(version,level); place(blocks(data(bytes)));
        int best=0,least=Integer.MAX_VALUE;
        for(int mask=0;mask<8;mask++) { mask(mask); format(mask); int cost=cost(); if(cost<least) { least=cost; best=mask; } mask(mask); }
        mask(best); format(best);
    }

    private byte[] data(byte[] bytes) {
        byte[] all=new byte[room(version,level)]; int[] at={0}; put(all,at,4,4); put(all,at,bytes.length,count(version)); for(byte one:bytes) put(all,at,one&255,8);
        // The end mark and the rest of its byte are zeros already.
        for(int i=(Math.min(at[0]+4,8*all.length)+7)/8,pad=0xEC;i<all.length;i++,pad^=0xEC^0x11) all[i]=(byte)pad;
        return all;
    }
    private static void put(byte[] into,int[] at,int value,int bits) { for(int i=bits-1;i>=0;i--,at[0]++) into[at[0]>>>3]|=(value>>>i&1)<<(7-(at[0]&7)); }

    private byte[] blocks(byte[] data) {
        int count=BLOCKS[level][version-1],check=CHECKS[level][version-1],all=raw(version),shorts=count-all%count,each=all/count-check; byte[][] parts=new byte[count][],checks=new byte[count][];
        for(int i=0,from=0;i<count;i++) { int long1=each+(i<shorts?0:1); parts[i]=Arrays.copyOfRange(data,from,from+=long1); checks[i]=checks(parts[i],check); }
        byte[] out=new byte[all]; int at=0; for(int i=0;i<=each;i++) for(byte[] part:parts) if(i<part.length) out[at++]=part[i]; for(int i=0;i<check;i++) for(byte[] part:checks) out[at++]=part[i]; return out;
    }
    /** The Reed-Solomon remainder of the data. */
    static byte[] checks(byte[] data,int count) {
        int[] by=new int[count]; by[count-1]=1; int root=1;
        for(int i=0;i<count;i++) { for(int j=0;j<count;j++) { by[j]=times(by[j],root); if(j+1<count) by[j]^=by[j+1]; } root=times(root,2); }
        byte[] rest=new byte[count]; for(byte one:data) { int lead=(one^rest[0])&255; System.arraycopy(rest,1,rest,0,count-1); rest[count-1]=0; for(int i=0;i<count;i++) rest[i]^=times(by[i],lead); } return rest;
    }
    static int times(int one,int other) { int product=0; for(int i=7;i>=0;i--) { product=product<<1^(product>>>7)*0x11D; product^=(other>>>i&1)*one; } return product; }

    private void set(int x,int y,boolean on) { dark[y][x]=on; fixed[y][x]=true; }
    private void frame() {
        for(int i=0;i<size;i++) { set(6,i,i%2==0); set(i,6,i%2==0); }
        for(int[] at:new int[][]{{3,3},{size-4,3},{3,size-4}}) for(int dy=-4;dy<=4;dy++) for(int dx=-4;dx<=4;dx++) { int x=at[0]+dx,y=at[1]+dy,far=Math.max(Math.abs(dx),Math.abs(dy)); if(x>=0 && y>=0 && x<size && y<size) set(x,y,far!=2 && far!=4); }
        int[] marks=marks(version); int last=marks.length-1;
        for(int i=0;i<=last;i++) for(int j=0;j<=last;j++) if(!(i==0 && j==0 || i==0 && j==last || i==last && j==0)) for(int dy=-2;dy<=2;dy++) for(int dx=-2;dx<=2;dx++) set(marks[i]+dx,marks[j]+dy,Math.max(Math.abs(dx),Math.abs(dy))!=1);
        format(0);
        if(version>=7) { int rest=version; for(int i=0;i<12;i++) rest=rest<<1^(rest>>>11)*0x1F25; int bits=version<<12|rest; for(int i=0;i<18;i++) { boolean on=(bits>>>i&1)!=0; int far=size-11+i%3; set(far,i/3,on); set(i/3,far,on); } }
    }
    static int[] marks(int version) {
        if(version==1) return new int[0]; int count=version/7+2,step=(version*4+count*2+1)/(count*2-2)*2; int[] at=new int[count]; at[0]=6; for(int i=count-1,place=version*4+10;i>0;i--,place-=step) at[i]=place; return at;
    }
    /** The level, 0 for M and 1 for L, and the mask, with their check. */
    static int bits(int level,int mask) { int says=level<<3|mask,rest=says; for(int i=0;i<10;i++) rest=rest<<1^(rest>>>9)*0x537; return (says<<10|rest)^0x5412; }
    private void format(int mask) {
        int bits=bits(level,mask);
        for(int i=0;i<15;i++) {
            boolean on=(bits>>>i&1)!=0;
            if(i<6) set(8,i,on); else if(i<8) set(8,i+1,on); else if(i==8) set(7,8,on); else set(14-i,8,on);
            if(i<8) set(size-1-i,8,on); else set(8,size-15+i,on);
        }
        set(8,size-8,true);
    }
    /** Up and down in columns two wide, from the right. */
    private void place(byte[] all) {
        int at=0; for(int right=size-1;right>=1;right-=2) { if(right==6) right=5; for(int i=0;i<size;i++) for(int j=0;j<2;j++) { int x=right-j,y=(right+1&2)==0?size-1-i:i; if(!fixed[y][x] && at<8*all.length) { dark[y][x]=(all[at>>>3]>>>7-(at&7)&1)!=0; at++; } } }
    }
    private void mask(int mask) { for(int y=0;y<size;y++) for(int x=0;x<size;x++) if(!fixed[y][x] && masked(mask,x,y)) dark[y][x]=!dark[y][x]; }
    static boolean masked(int mask,int x,int y) {
        switch(mask) { case 0: return (x+y)%2==0; case 1: return y%2==0; case 2: return x%3==0; case 3: return (x+y)%3==0; case 4: return (x/3+y/2)%2==0; case 5: return x*y%2+x*y%3==0; case 6: return (x*y%2+x*y%3)%2==0; default: return ((x+y)%2+x*y%3)%2==0; }
    }
    /** How hard it is to read: long runs, blocks, what looks like a corner, and too much of one colour. */
    private int cost() {
        int cost=0,on=0;
        for(int way=0;way<2;way++) for(int a=0;a<size;a++) {
            int run=0,last=0; boolean before=false;
            for(int b=0;b<size;b++) { boolean now=way==0?dark[a][b]:dark[b][a]; if(b>0 && now==before) run++; else run=1; before=now; if(run==5) cost+=3; else if(run>5) cost++; last=(last<<1|(now?1:0))&0x7FF; if(b>=10 && (last==0x5D0 || last==0x05D)) cost+=40; }
        }
        for(int y=0;y<size;y++) for(int x=0;x<size;x++) { if(dark[y][x]) on++; if(x+1<size && y+1<size && dark[y][x]==dark[y][x+1] && dark[y][x]==dark[y+1][x] && dark[y][x]==dark[y+1][x+1]) cost+=3; }
        return cost+Math.abs(on*20-size*size*10)/(size*size)*10;
    }
}
