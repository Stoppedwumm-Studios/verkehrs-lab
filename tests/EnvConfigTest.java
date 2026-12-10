import java.nio.file.*;
public class EnvConfigTest {
 static void check(boolean yes,String message){if(!yes)throw new AssertionError(message);System.out.println("PASS: "+message);}
 public static void main(String[] args)throws Exception{
  Path d=Files.createTempDirectory("dotenv-test"),p=d.resolve(".env");
  try{
   check(EnvConfig.read(p).isEmpty(),"Missing dotenv is optional");
   Files.writeString(p,"\ufeff# comment\r\nexport PORT = \"9090\" # comment\r\nTRAFFIC_COMPUTE='C:\\Program Files\\worker.exe'\r\nA=one#two\nB=three # comment\nEMPTY=\nA=last\nESC=\"a\\nb\"\nLITERAL=$(echo no)\n");
   var m=EnvConfig.read(p);check(m.get("PORT").equals("9090"),"BOM, CRLF, export and quoted port");check(m.get("TRAFFIC_COMPUTE").equals("C:\\Program Files\\worker.exe"),"Single-quoted Windows path");check(m.get("A").equals("last")&&m.get("B").equals("three")&&m.get("EMPTY").isEmpty(),"Duplicates, inline comments and empty values");check(m.get("ESC").equals("a\nb")&&m.get("LITERAL").equals("$(echo no)"),"Escapes and literal shell text");
   check(EnvConfig.port("0")==0&&EnvConfig.port("65535")==65535,"Port boundaries and CLI override");
   for(String v:new String[]{"-1","65536","abc",""}){try{EnvConfig.port(v);throw new AssertionError("Accepted invalid port");}catch(IllegalArgumentException expected){}}
   check(true,"Invalid ports rejected");Files.writeString(p,"PORT=\"unterminated\n");try{EnvConfig.read(p);throw new AssertionError("Accepted malformed dotenv");}catch(java.io.IOException expected){check(expected.getMessage().contains("line 1"),"Malformed dotenv diagnosed without value disclosure");}
  }finally{Files.deleteIfExists(p);Files.deleteIfExists(d);}
 }
}
