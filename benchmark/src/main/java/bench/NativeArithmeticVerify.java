package bench;
import benchpayload.Kernel;
import java.io.*;
import java.security.*;
public final class NativeArithmeticVerify {
    public static void main(String[] args) throws Exception {
        NativeArithmeticBenchmark state=new NativeArithmeticBenchmark(); state.setup();
        MessageDigest digest=MessageDigest.getInstance("SHA-256");
        DataOutputStream out=new DataOutputStream(new DigestOutputStream(new OutputStream(){public void write(int b){}},digest));
        for(int i=0;i<1024;i++) {
            out.writeLong(Kernel.tiny(state.seeds[i],state.numbers[i]));
            out.writeLong(Kernel.loop(state.seeds[i],64));
            out.writeLong(Kernel.array(state.arrays[i],state.numbers[i]));
            out.writeInt(Kernel.exceptions(state.numbers[i],(i&15)==0?0:3));
        }
        StringBuilder hex=new StringBuilder(); for(byte b:digest.digest())hex.append(String.format("%02x",b&255));
        System.out.println("VERIFY cases=4096 sha256="+hex);
    }
}
