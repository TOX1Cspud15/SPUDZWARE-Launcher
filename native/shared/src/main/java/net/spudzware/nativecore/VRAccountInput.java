package net.spudzware.nativecore;

import java.util.Arrays;

/** Controller keyboard state, never persisted or included in the panel texture. */
public final class VRAccountInput {
    private final char[] email=new char[254],password=new char[1024];private int emailLength,passwordLength;
    public synchronized void append(boolean secret,char value){if(value<32||value>126)return;if(secret){if(passwordLength<password.length)password[passwordLength++]=value;}else if(emailLength<email.length)email[emailLength++]=value;}
    public synchronized void erase(boolean secret){if(secret){if(passwordLength>0)password[--passwordLength]='\0';}else if(emailLength>0)email[--emailLength]='\0';}
    public synchronized String email(){return new String(email,0,emailLength);}
    public synchronized char[] password(){return Arrays.copyOf(password,passwordLength);}
    public synchronized String masked(){if(passwordLength==0)return "Enter SPUDZWARE password";char[] mask=new char[Math.min(passwordLength,32)];Arrays.fill(mask,'•');return new String(mask);}
    public synchronized void clearPassword(){Arrays.fill(password,'\0');passwordLength=0;}
    public synchronized void clear(){Arrays.fill(email,'\0');emailLength=0;clearPassword();}
    public static char key(int page,int index){int value=32+page*30+index;return page>=0&&page<4&&index>=0&&index<30&&value<=126?(char)value:'\0';}
}
