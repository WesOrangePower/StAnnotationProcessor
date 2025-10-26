package eu.tooizi.annotations;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.Locale;
import javax.tools.*;
import org.junit.jupiter.api.Test;

public class ProcessorIntegrationTest {

  @Test
  public void generatesRedirectingMethods() throws Exception {
    String src = """
        package testcases;
        import eu.tooizi.annotations.RedirectGetter;
        import eu.tooizi.annotations.RedirectSetter;
        import eu.tooizi.annotations.RedirectionTarget;
        public class MessageData {
          @RedirectGetter(coalesce = true)
          @RedirectSetter
          private String name;
          @RedirectGetter
          private Boolean read;
          @RedirectionTarget
          private MessageData inner;
          public void setInner(MessageData inner){ this.inner = inner; }
        }
        """;

    Path tempDir = Files.createTempDirectory("aptest");
    Path srcDir = tempDir.resolve("src");
    Path outDir = tempDir.resolve("out");
    Files.createDirectories(srcDir);
    Files.createDirectories(outDir);

    Path javaFile = srcDir.resolve("MessageData.java");
    Files.writeString(javaFile, src);

    JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
    assertNotNull(compiler, "JDK compiler required to run this test");

    StandardJavaFileManager fm = compiler.getStandardFileManager(null, Locale.getDefault(), StandardCharsets.UTF_8);
    Iterable<? extends JavaFileObject> files = fm.getJavaFileObjectsFromFiles(Collections.singletonList(javaFile.toFile()));

    String cp = System.getProperty("java.class.path");
    String[] options = new String[]{
        "-d", outDir.toString(),
        "-classpath", cp,
        "--add-exports", "jdk.compiler/com.sun.tools.javac.api=ALL-UNNAMED",
        "--add-exports", "jdk.compiler/com.sun.tools.javac.code=ALL-UNNAMED",
        "--add-exports", "jdk.compiler/com.sun.tools.javac.processing=ALL-UNNAMED",
        "--add-exports", "jdk.compiler/com.sun.tools.javac.tree=ALL-UNNAMED",
        "--add-exports", "jdk.compiler/com.sun.tools.javac.util=ALL-UNNAMED"
    };

    DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
    JavaCompiler.CompilationTask task = compiler.getTask(null, fm, diagnostics, Arrays.asList(options), null, files);
    task.setProcessors(Collections.singletonList(new RedirectCoalesceAnnotationProcessor()));

    Boolean ok = task.call();
    if (!ok) {
      StringBuilder sb = new StringBuilder();
      for (Diagnostic<?> d : diagnostics.getDiagnostics()) {
        sb.append(d.getKind()).append(": ").append(d.getMessage(Locale.getDefault())).append("\n");
      }
      fail("Compilation failed:\n" + sb);
    }

    try (URLClassLoader cl = new URLClassLoader(new URL[]{outDir.toUri().toURL()}, this.getClass().getClassLoader())) {
      Class<?> mdClass = cl.loadClass("testcases.MessageData");
      Object parent = mdClass.getDeclaredConstructor().newInstance();
      Object inner = mdClass.getDeclaredConstructor().newInstance();

      // parent.setInner(inner)
      Method setInner = mdClass.getDeclaredMethod("setInner", mdClass);
      setInner.invoke(parent, inner);

      // parent.setName("X") -> inner.name = "X"
      Method setName = mdClass.getDeclaredMethod("setName", String.class);
      setName.invoke(parent, "X");
      Method getName = mdClass.getDeclaredMethod("getName");
      Object name = getName.invoke(parent);
      assertEquals("X", name);

      // coalesce: set inner.name = null, set parent.name = "P" -> getName() == "P"
      java.lang.reflect.Field fInner = mdClass.getDeclaredField("inner");
      fInner.setAccessible(true);
      Object innerRef = fInner.get(parent);
      java.lang.reflect.Field fName = mdClass.getDeclaredField("name");
      fName.setAccessible(true);
      fName.set(parent, "P");
      java.lang.reflect.Field fInnerName = mdClass.getDeclaredField("name");
      fInnerName.setAccessible(true);
      fInnerName.set(innerRef, null);
      Object name2 = getName.invoke(parent);
      assertEquals("P", name2);

      // isRead delegates to inner.read
      java.lang.reflect.Field fRead = mdClass.getDeclaredField("read");
      fRead.setAccessible(true);
      fRead.set(innerRef, Boolean.TRUE);
      Method isRead = mdClass.getDeclaredMethod("isRead");
      Object readVal = isRead.invoke(parent);
      assertEquals(Boolean.TRUE, readVal);
    }
  }
}
