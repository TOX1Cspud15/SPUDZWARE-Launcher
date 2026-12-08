package net.spudzware.nativecore;

import java.io.IOException;
import java.util.Arrays;

/** Existing desktop SPUDZWARE session contract. Never used for Microsoft login. */
public final class ServiceLoginPolicy {
    public static final String LOGIN_PATH="/api/auth/login";
    public static void request(String path,String method,boolean session) throws IOException {
        if(path==null||path.contains("..")||path.contains("\\")||path.contains("?")||path.contains("#")||path.chars().anyMatch(Character::isISOControl))throw new IOException("Unsafe service endpoint.");
        if(LOGIN_PATH.equals(path)){
            if(!"POST".equals(method)||session)throw new IOException("Invalid SPUDZWARE sign-in request.");
        }else if(!path.startsWith("/api/launcher/")||!Arrays.asList("GET","POST","PUT","PATCH","DELETE").contains(method))throw new IOException("Unsafe service endpoint.");
    }
    public static String email(String value) throws IOException {
        if(value==null)throw new IOException("Enter your SPUDZWARE email address.");String email=value.trim();
        if(email.isEmpty()||email.length()>254||!email.contains("@")||email.chars().anyMatch(Character::isISOControl))throw new IOException("Enter your SPUDZWARE email address.");return email;
    }
    public static void password(char[] value) throws IOException {
        if(value==null||value.length==0||value.length>1024)throw new IOException("Enter your SPUDZWARE password.");
    }
    public static String identity(String id) throws IOException {
        if(id==null||id.isEmpty()||id.length()>128||id.chars().anyMatch(Character::isISOControl))throw new IOException("Invalid SPUDZWARE account identity.");return id;
    }
    public static String name(String value) throws IOException {
        if(value==null||value.chars().anyMatch(Character::isISOControl))throw new IOException("Invalid SPUDZWARE account name.");return value.substring(0,Math.min(128,value.length()));
    }
}
