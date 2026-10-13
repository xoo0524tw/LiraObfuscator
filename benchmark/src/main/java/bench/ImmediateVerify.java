package bench;
import benchpayload.ImmediateKernel;
import java.security.MessageDigest;
public final class ImmediateVerify {
    public static void main(String[] args) throws Exception {
        ImmediateBenchmark state = new ImmediateBenchmark(); state.setup();
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        for (int input : state.inputs) {
            int result = ImmediateKernel.immediates(input,64);
            for (int shift=24;shift>=0;shift-=8) digest.update((byte)(result >>> shift));
        }
        StringBuilder hex = new StringBuilder(); for (byte b:digest.digest()) hex.append(String.format("%02x", b & 255));
        System.out.println("VERIFY cases=1024 sha256="+hex);
    }
}
