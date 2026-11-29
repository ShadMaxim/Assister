import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

public class Probe {
    public static void main(String[] args) throws Exception {
        Path helper = Path.of(System.getProperty("jpackage.app-path")).getParent().resolve("PermissionHelper");
        Process process = new ProcessBuilder(helper.toString()).redirectErrorStream(true).start();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        int status = process.waitFor();
        System.out.print(output);
        if (status != 0) throw new IllegalStateException("Helper exit: " + status);
    }
}
