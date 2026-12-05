package br.com.metis.passport;
import java.nio.file.Files;
public final class PassportSelfTest {
    public static void main(String[] args) throws Exception {
        var dir=Files.createTempDirectory("lastro-test"); var s=PassportService.open(dir); byte[] original={1,2,3}; String signature=s.sign(original);
        if(!s.verify(original,signature)||s.verify(new byte[]{1,2,4},signature)||s.verify(original,"bad")||!PassportService.open(dir).verify(original,signature))throw new AssertionError();
        System.out.println("PASS: assinatura, adulteração e persistência das chaves");
        Files.delete(dir.resolve("issuer-private.pk8"));Files.delete(dir.resolve("issuer-public.der"));Files.delete(dir);
    }
}
