package io.avaje.prisms.test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.PrintWriter;
import java.net.URI;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.Collections;
import java.util.Set;

import javax.annotation.processing.Filer;
import javax.annotation.processing.ProcessingEnvironment;
import javax.lang.model.SourceVersion;
import javax.tools.FileObject;
import javax.tools.JavaFileObject;
import javax.tools.JavaFileObject.Kind;
import javax.tools.StandardLocation;
import javax.tools.ToolProvider;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class APContextTest {

  @AfterEach
  void clearContext() {
    APContext.clear();
  }

  private void init(Filer filer) {
    var env = mock(ProcessingEnvironment.class);
    when(env.getSourceVersion()).thenReturn(SourceVersion.latest());
    when(env.getFiler()).thenReturn(filer);
    APContext.init(env);
    verifyNoInteractions(filer);
  }

  @Test
  void runAnnotationProcessor() throws Exception {
    final var source = Paths.get("src").toAbsolutePath().toString();

    final var files = getSourceFiles(source);

    final var compiler = ToolProvider.getSystemJavaCompiler();

    final var task =
        compiler.getTask(new PrintWriter(System.out), null, null, Arrays.asList(), null, files);
    task.setProcessors(Arrays.asList(new TestProcessor()));

    assertThat(task.call()).isTrue();
  }

  @Test
  void detectsTestCompilationOncePerContextWithoutCreatingResources() throws IOException {
    for (var path : Arrays.asList("build/classes/java/test", "target/test-classes", "target/classes")) {
      var filer = mock(Filer.class);
      var probe = mock(FileObject.class);
      when(probe.toUri()).thenReturn(URI.create("file:///project/" + path + "/probe"));
      when(filer.getResource(eq(StandardLocation.CLASS_OUTPUT), eq(""), anyString())).thenReturn(probe);
      init(filer);

      boolean expected = !path.equals("target/classes");
      assertThat(APContext.isTestCompilation()).isEqualTo(expected);
      assertThat(APContext.isTestCompilation()).isEqualTo(expected);
      verify(filer).getResource(eq(StandardLocation.CLASS_OUTPUT), eq(""), anyString());
      verifyNoMoreInteractions(filer);
      APContext.clear();
    }
  }

  @Test
  void fallsBackWhenEcjRequiresAnExistingResource() throws IOException {
    var filer = mock(Filer.class);
    var probe = mock(FileObject.class);
    when(probe.toUri()).thenReturn(URI.create("file:///project/target/test-classes/probe"));
    when(filer.getResource(eq(StandardLocation.CLASS_OUTPUT), eq(""), anyString()))
      .thenThrow(new FileNotFoundException());
    when(filer.createResource(eq(StandardLocation.CLASS_OUTPUT), eq(""), anyString())).thenReturn(probe);
    init(filer);

    assertThat(APContext.isTestCompilation()).isTrue();
    assertThat(APContext.isTestCompilation()).isTrue();
    verify(filer).createResource(eq(StandardLocation.CLASS_OUTPUT), eq(""), anyString());
  }

  @Test
  void cachesOtherProbeFailuresWithoutCreatingResources() throws IOException {
    var filer = mock(Filer.class);
    when(filer.getResource(eq(StandardLocation.CLASS_OUTPUT), eq(""), anyString()))
      .thenThrow(new IOException());
    init(filer);

    assertThat(APContext.isTestCompilation()).isFalse();
    assertThat(APContext.isTestCompilation()).isFalse();
    verify(filer).getResource(eq(StandardLocation.CLASS_OUTPUT), eq(""), anyString());
    verifyNoMoreInteractions(filer);
  }

  private Iterable<JavaFileObject> getSourceFiles(String source) throws Exception {
    final var compiler = ToolProvider.getSystemJavaCompiler();
    final var files = compiler.getStandardFileManager(null, null, null);

    files.setLocation(StandardLocation.SOURCE_PATH, Arrays.asList(new File(source)));

    final Set<Kind> fileKinds = Collections.singleton(Kind.SOURCE);
    return files.list(StandardLocation.SOURCE_PATH, "", fileKinds, true);
  }
}
