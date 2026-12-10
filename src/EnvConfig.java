import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Read project-local dotenv configuration without executing shell code. */
final class EnvConfig {
 private static Map<String,String> values=Map.of();
 private EnvConfig(){}
 static void load() throws IOException {values=read(Path.of(".env"));}
 static String get(String key){String inherited=System.getenv(key);return inherited!=null?inherited:values.get(key);}
 static Map<String,String> read(Path file)throws IOException {
  if(Files.notExists(file))return Map.of();
  Map<String,String> result=new LinkedHashMap<>();int line=0;
  for(String raw:Files.readAllLines(file,StandardCharsets.UTF_8)){
   line++;if(line==1&&raw.startsWith("\ufeff"))raw=raw.substring(1);
   String s=raw.trim();if(s.isEmpty()||s.startsWith("#"))continue;
   if(s.startsWith("export ")||s.startsWith("export\t"))s=s.substring(6).trim();
   int eq=s.indexOf('=');if(eq<1)throw invalid(line);
   String key=s.substring(0,eq).trim();if(!key.matches("[A-Za-z_][A-Za-z0-9_]*"))throw invalid(line);
   String value=s.substring(eq+1).stripLeading();
   if(!value.isEmpty()&&(value.charAt(0)=='\''||value.charAt(0)=='"')){
    char quote=value.charAt(0);StringBuilder out=new StringBuilder();int i=1;boolean closed=false;
    while(i<value.length()){
     char c=value.charAt(i++);if(c==quote){closed=true;break;}
     if(quote=='"'&&c=='\\'&&i<value.length()){
      char escaped=value.charAt(i);switch(escaped){case 'n'->out.append('\n');case 'r'->out.append('\r');case 't'->out.append('\t');case '"','\\'->out.append(escaped);default->{out.append(c);continue;}}i++;
     }else out.append(c);
    }
    String tail=value.substring(i).trim();if(!closed||!tail.isEmpty()&&!tail.startsWith("#"))throw invalid(line);value=out.toString();
   }else{
    for(int i=0;i<value.length();i++)if(value.charAt(i)=='#'&&(i==0||Character.isWhitespace(value.charAt(i-1)))){value=value.substring(0,i);break;}
    value=value.stripTrailing();
   }
   result.put(key,value);
  }
  return Map.copyOf(result);
 }
 private static IOException invalid(int line){return new IOException("Invalid .env syntax at line "+line);}
 static int port(String cli){String raw=cli!=null?cli:get("PORT");if(raw==null)return 8080;try{int n=Integer.parseInt(raw.trim());if(n>=0&&n<=65535)return n;}catch(NumberFormatException ignored){}throw new IllegalArgumentException("Invalid PORT/--port: expected an integer from 0 to 65535");}
}
