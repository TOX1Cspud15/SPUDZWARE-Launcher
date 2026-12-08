package net.spudzware.nativecore;

import java.io.IOException;
import java.net.*;
import javax.net.ssl.SSLException;

/** Phone-only error labels. Never copies exception prose, URLs, tokens or passwords. */
public final class PhoneAccountFailure {
    private PhoneAccountFailure() {}
    public static String category(Throwable error) {
        String category=error instanceof IOException?"NETWORK_OR_RESPONSE":"ACCOUNT_RESPONSE";int depth=0;
        for(Throwable value=error;value!=null&&depth++<8;value=value.getCause()) {
            if(value instanceof SSLException || value instanceof java.security.cert.CertificateException)return "TLS_CERTIFICATE";
            if(value instanceof UnknownHostException)category="DNS";
            else if(value instanceof SocketTimeoutException)category="TIMEOUT";
            else if(value instanceof SocketException)category="CONNECTION";
        }
        return category;
    }
    public static boolean transientNetwork(Throwable error) {
        String category=category(error);
        return category.equals("DNS") || category.equals("TIMEOUT") || category.equals("CONNECTION");
    }
    public static String message(String provider,String stage,Throwable error) {
        String category=category(error);
        return provider+" network request failed ["+category+"] at "+stage+". "+
            (category.equals("TLS_CERTIFICATE")?"The secure connection could not be verified. Check the device clock and network; certificate checks remain enabled.":
            category.equals("DNS")?"The account service address could not be resolved. Check the connection and retry.":
            category.equals("TIMEOUT")?"The account service did not reply in time. Retry when the connection is stable.":
            category.equals("CONNECTION")?"The connection to the account service was interrupted. Please retry.":
            "The request or service response could not be completed. Please retry.");
    }
}
