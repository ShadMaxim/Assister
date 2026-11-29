import java.nio.file.Path;
import javax.swing.*;

public class Bridge {
    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            JFrame window = new JFrame("Assister JVM — проверка речи");
            JButton button = new JButton("Открыть Swift-помощник");
            button.addActionListener(event -> {
                try {
                    Path launcher = Path.of(System.getProperty("jpackage.app-path"));
                    Path helper = launcher.getParent().resolve("PermissionHelper.app/Contents/MacOS/AssisterPermissions");
                    Process child = new ProcessBuilder(helper.toString()).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.INHERIT).start();
                    child.onExit().thenAccept(done -> SwingUtilities.invokeLater(() -> { button.setEnabled(true); button.setText("Помощник завершён: " + done.exitValue()); }));
                    button.setEnabled(false);
                    button.setText("Помощник запущен");
                } catch (Exception error) {
                    JOptionPane.showMessageDialog(window, error.toString());
                }
            });
            window.add(button);
            window.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
            window.setSize(400, 130);
            window.setLocationRelativeTo(null);
            window.setVisible(true);
        });
    }
}
