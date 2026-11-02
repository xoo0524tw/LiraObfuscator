package net.allenpixel.obfuscator.nativetool.rewrite;

import net.allenpixel.obfuscator.nativetool.classfile.ClassFile;
import java.io.*;
import java.util.Arrays;

/** Eight bytes preserve switch alignment and all relative branches in the old body. */
final class ClinitPrefix {
    static void insert(ClassFile.CodeAttr code, int cls, int register) throws IOException {
        if (code.code.length > 65527) throw new IllegalArgumentException("clinit too large to prefix");
        byte[] body = new byte[code.code.length + 8];
        body[0]=0x13; body[1]=(byte)(cls>>8); body[2]=(byte)cls;
        body[3]=(byte)0xb8; body[4]=(byte)(register>>8); body[5]=(byte)register;
        System.arraycopy(code.code,0,body,8,code.code.length);
        code.code=body; code.maxStack=Math.max(1,code.maxStack);
        for (ClassFile.ExcEntry e : code.exceptions) { e.startPc+=8; e.endPc+=8; e.handlerPc+=8; }
        for (ClassFile.Attr a : code.attributes) {
            if (a.name.equals("StackMapTable")) a.data=frames(a.data);
            else if (a.name.equals("LineNumberTable") || a.name.equals("LocalVariableTable") || a.name.equals("LocalVariableTypeTable")) {
                byte[] data=Arrays.copyOf(a.data,a.data.length);
                int count=u2(data,0), size=a.name.equals("LineNumberTable")?4:10;
                for(int i=0;i<count;i++) put2(data,2+i*size,u2(data,2+i*size)+8);
                a.data=data;
            } else throw new IllegalArgumentException("Unsupported clinit Code attribute: " + a.name);
        }
    }
    private static byte[] frames(byte[] raw) throws IOException {
        DataInputStream in=new DataInputStream(new ByteArrayInputStream(raw));
        ByteArrayOutputStream bytes=new ByteArrayOutputStream(); DataOutputStream out=new DataOutputStream(bytes);
        int n=in.readUnsignedShort(); out.writeShort(n);
        for(int i=0;i<n;i++) {
            int tag=in.readUnsignedByte(), bump=i==0?8:0;
            if(tag<=63) { int delta=tag+bump; if(delta<=63) out.writeByte(delta); else {out.writeByte(251);out.writeShort(delta);} }
            else if(tag<=127) {int delta=tag-64+bump; if(delta<=63)out.writeByte(64+delta);else{out.writeByte(247);out.writeShort(delta);} type(in,out);}
            else if(tag==247) {out.writeByte(tag);out.writeShort(in.readUnsignedShort()+bump);type(in,out);}
            else if(tag>=248 && tag<=254) {out.writeByte(tag);out.writeShort(in.readUnsignedShort()+bump);for(int j=0;j<tag-251;j++)type(in,out);}
            else if(tag==255) {out.writeByte(tag);out.writeShort(in.readUnsignedShort()+bump);for(int k=0;k<2;k++){int count=in.readUnsignedShort();out.writeShort(count);for(int j=0;j<count;j++)type(in,out);}}
            else throw new IllegalArgumentException("Invalid stack frame " + tag);
        }
        if(in.available()!=0)throw new IllegalArgumentException("Trailing stack frames");
        return bytes.toByteArray();
    }
    private static void type(DataInputStream in,DataOutputStream out)throws IOException {
        int t=in.readUnsignedByte();out.writeByte(t);
        if(t==7)out.writeShort(in.readUnsignedShort()); else if(t==8)out.writeShort(in.readUnsignedShort()+8);
        else if(t>8)throw new IllegalArgumentException("Invalid verification type");
    }
    private static int u2(byte[] b,int p){return (b[p]&255)*256+(b[p+1]&255);}
    private static void put2(byte[] b,int p,int v){if(v>65535)throw new IllegalArgumentException("Offset overflow");b[p]=(byte)(v>>8);b[p+1]=(byte)v;}
}
