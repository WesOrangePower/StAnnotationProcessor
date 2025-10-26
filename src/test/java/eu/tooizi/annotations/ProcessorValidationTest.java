package eu.tooizi.annotations;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import javax.tools.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Validation tests for error conditions reported by RedirectCoalesceAnnotationProcessor.
 */
public class ProcessorValidationTest {

  private Path tempDir;
  private Path srcDir;
  @SuppressWarnings("FieldCanBeLocal")
  private Path outDir;
  private JavaCompiler compiler;
  private StandardJavaFileManager fm;
  private String[] commonOptions;

  @BeforeEach
  public void setUp() throws IOException {
    tempDir = Files.createTempDirectory("aptest-invalid");
    srcDir = tempDir.resolve("src");
    outDir = tempDir.resolve("out");
    Files.createDirectories(srcDir);
    Files.createDirectories(outDir);

    compiler = ToolProvider.getSystemJavaCompiler();
    assertNotNull(compiler, "JDK compiler required to run these tests");
    fm = compiler.getStandardFileManager(null, Locale.getDefault(), StandardCharsets.UTF_8);

    String cp = System.getProperty("java.class.path");
    commonOptions = new String[]{
        "-d", outDir.toString(),
        "-classpath", cp,
        "--add-exports", "jdk.compiler/com.sun.tools.javac.api=ALL-UNNAMED",
        "--add-exports", "jdk.compiler/com.sun.tools.javac.code=ALL-UNNAMED",
        "--add-exports", "jdk.compiler/com.sun.tools.javac.processing=ALL-UNNAMED",
        "--add-exports", "jdk.compiler/com.sun.tools.javac.tree=ALL-UNNAMED",
        "--add-exports", "jdk.compiler/com.sun.tools.javac.util=ALL-UNNAMED"
    };
  }

  @AfterEach
  public void tearDown() throws IOException {
    if (fm != null) fm.close();
    // Best-effort cleanup; not critical if deletion fails on CI
    try { deleteRecursively(tempDir); } catch (Exception ignored) {}
  }

  private void deleteRecursively(Path p) throws IOException {
    if (p == null || !Files.exists(p)) return;
    if (Files.isDirectory(p)) {
      try (var s = Files.list(p)) {
        s.forEach(child -> {
          try { deleteRecursively(child); } catch (IOException ignored) {}
        });
      }
    }
    Files.deleteIfExists(p);
  }

  private CompilationResult compileSource(String className, String src) throws IOException {
    Path javaFile = srcDir.resolve(className + ".java");
    Files.writeString(javaFile, src);

    Iterable<? extends JavaFileObject> files = fm.getJavaFileObjectsFromFiles(Collections.singletonList(javaFile.toFile()));

    DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
    JavaCompiler.CompilationTask task = compiler.getTask(null, fm, diagnostics, Arrays.asList(commonOptions), null, files);
    task.setProcessors(Collections.singletonList(new RedirectCoalesceAnnotationProcessor()));
    boolean ok = Boolean.TRUE.equals(task.call());
    return new CompilationResult(ok, diagnostics.getDiagnostics());
  }

  private static String pkg(String body) {
    return "package invalid;\n" +
        "import eu.tooizi.annotations.*;\n" +
        body;
  }

  @Test
  public void redirectGetterWithoutTargetFails() throws Exception {
    String src = pkg(
        """
            public class NoTargetGetter {
              @RedirectGetter
              private String name;
            }
            """
    );

    CompilationResult res = compileSource("NoTargetGetter", src);
    assertFalse(res.ok, "Compilation should fail when @RedirectGetter is used without @RedirectionTarget");
    assertTrue(res.containsErrorMessage("@RedirectGetter used but no @RedirectionTarget field found in the same class."),
        () -> "Expected diagnostic not found. Actual diagnostics:\n" + res.format());
  }

  @Test
  public void redirectSetterWithoutTargetFails() throws Exception {
    String src = pkg(
        """
            public class NoTargetSetter {
              @RedirectSetter
              private String name;
            }
            """
    );

    CompilationResult res = compileSource("NoTargetSetter", src);
    assertFalse(res.ok, "Compilation should fail when @RedirectSetter is used without @RedirectionTarget");
    assertTrue(res.containsErrorMessage("@RedirectSetter used but no @RedirectionTarget field found in the same class."),
        () -> "Expected diagnostic not found. Actual diagnostics:\n" + res.format());
  }

  @Test
  public void multipleRedirectionTargetsFail() throws Exception {
    String src = pkg(
        """
            public class MultipleTargets {
              @RedirectionTarget private MultipleTargets t1;
              @RedirectionTarget private MultipleTargets t2;
            }
            """
    );

    CompilationResult res = compileSource("MultipleTargets", src);
    assertFalse(res.ok, "Compilation should fail when multiple @RedirectionTarget fields exist");
    assertTrue(res.containsErrorMessage("Only one @RedirectionTarget is allowed per class."),
        () -> "Expected diagnostic not found. Actual diagnostics:\n" + res.format());
  }

  @Test
  public void redirectionTargetTypeMustMatchEnclosingClass() throws Exception {
    String src = pkg(
        """
            public class WrongTargetType {
              static class Other {}
              @RedirectionTarget private Other inner;
            }
            """
    );

    CompilationResult res = compileSource("WrongTargetType", src);
    assertFalse(res.ok, "Compilation should fail when @RedirectionTarget is not the same type as enclosing class");
    assertTrue(res.containsErrorMessage("@RedirectionTarget field must have the same type as its enclosing class."),
        () -> "Expected diagnostic not found. Actual diagnostics:\n" + res.format());
  }

  @SuppressWarnings("ClassCanBeRecord")
  private static class CompilationResult {
    final boolean ok;
    final List<Diagnostic<? extends JavaFileObject>> diagnostics;

    CompilationResult(boolean ok, List<Diagnostic<? extends JavaFileObject>> diagnostics) {
      this.ok = ok;
      this.diagnostics = diagnostics;
    }

    boolean containsErrorMessage(String needle) {
      for (Diagnostic<?> d : diagnostics) {
        if (d.getKind() == Diagnostic.Kind.ERROR && String.valueOf(d.getMessage(Locale.getDefault())).contains(needle)) {
          return true;
        }
      }
      return false;
    }

    String format() {
      StringBuilder sb = new StringBuilder();
      for (Diagnostic<?> d : diagnostics) {
        sb.append(d.getKind()).append(": ")
          .append(d.getMessage(Locale.getDefault()))
          .append(" at ")
          .append(d.getSource())
          .append("\n");
      }
      return sb.toString();
    }
  }
}
