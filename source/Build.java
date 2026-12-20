import javax.tools.ToolProvider;
import java.io.*;
import java.nio.file.*;
import java.util.jar.*;
class Build {
 public static void main(String[] args) throws Exception {
    Files.createDirectories(Path.of("out"));
    var compiler = ToolProvider.getSystemJavaCompiler();
    System.out.println("Compiler "+compiler);
    if(compiler.run(null,null,null,"-encoding","UTF-8","--release","17","-d","out","src/Engine.java","src/Drive.java","src/Verify.java","src/Render.java","src/LowRateReplay.java")!=0)System.exit(1);
    Manifest m=new Manifest();m.getMainAttributes().putValue("Manifest-Version","1.0");m.getMainAttributes().putValue("Main-Class","Drive");
    try(var zip=new JarOutputStream(new FileOutputStream("PRAAN-Mesh.jar"),m)){
     for(String folder:new String[]{"out","assets"})try(var files=Files.list(Path.of(folder))){
      for(Path path:files.sorted().toList())if(Files.isRegularFile(path)){
        zip.putNextEntry(new JarEntry(path.getFileName().toString()));Files.copy(path,zip);zip.closeEntry();
      }
     }
    }
 }
}
