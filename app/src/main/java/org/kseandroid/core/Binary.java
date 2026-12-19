package org.kseandroid.core;
import java.io.*;
import java.nio.*;
import java.nio.charset.*;
import java.security.*;
import java.util.*;
public final class Binary {
    public static final Charset CP=Charset.forName("windows-1251");
    public static void check(boolean b,String m){if(!b)throw new IllegalArgumentException(m);}
    public static void range(long o,long n,long size){check(o>=0&&n>=0&&o<=size&&n<=size-o,"Данные за пределами файла");}
    public static int i(long n){check(n>=0&&n<=Integer.MAX_VALUE,"Слишком большой размер");return (int)n;}
    public static long u32(byte[] d,int p){range(p,4,d.length);return ((long)d[p]&255)|(((long)d[p+1]&255)<<8)|(((long)d[p+2]&255)<<16)|(((long)d[p+3]&255)<<24);}
    public static int u16(byte[] d,int p){range(p,2,d.length);return (d[p]&255)|((d[p+1]&255)<<8);}
    public static long u64(byte[] d,int p){long lo=u32(d,p),hi=u32(d,p+4);check(hi<=0x7fffffffL,"64-bit overflow");return (hi<<32)|lo;}
    public static byte[] cut(byte[] d,long p,long n){range(p,n,d.length);return Arrays.copyOfRange(d,i(p),i(p+n));}
    public static byte[] le(long v){return new byte[]{(byte)v,(byte)(v>>>8),(byte)(v>>>16),(byte)(v>>>24)};}
    public static void put(byte[] d,int p,long v){System.arraycopy(le(v),0,d,p,4);}
    public static void w(ByteArrayOutputStream b,long v){b.writeBytes(le(v));}
    public static String ascii(byte[] b){return new String(b,StandardCharsets.US_ASCII);}
    public static String zero(byte[] b){int n=0;while(n<b.length&&b[n]!=0)n++;return ascii(cut(b,0,n));}
    public static String text(byte[] b,Charset c){try{return c.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(b)).toString();}catch(CharacterCodingException e){throw new IllegalArgumentException("Ошибка кодировки "+c,e);}}
    public static byte[] encode(String s,Charset c){try{ByteBuffer b=c.newEncoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).encode(CharBuffer.wrap(s));byte[] r=new byte[b.remaining()];b.get(r);return r;}catch(CharacterCodingException e){throw new IllegalArgumentException("Символ не поддерживается "+c,e);}}
    public static byte[] concat(byte[]... parts){ByteArrayOutputStream r=new ByteArrayOutputStream();for(byte[] p:parts)r.writeBytes(p);return r.toByteArray();}
    public static String sha(byte[] b){try{byte[] d=MessageDigest.getInstance("SHA-256").digest(b);StringBuilder s=new StringBuilder();for(byte v:d)s.append(String.format(Locale.ROOT,"%02x",v&255));return s.toString();}catch(Exception e){throw new IllegalStateException(e);}}
    public static String lower(String s){return s.toLowerCase(Locale.ROOT);}
    public static String path(String s){s=s.replace('\\','/');check(!s.startsWith("/")&&!s.contains(":")&&!s.contains("\0"),"Небезопасный путь");for(String x:s.split("/",-1))check(!x.isEmpty()&&!x.equals(".")&&!x.equals(".."),"Небезопасный путь");return lower(s);}
    public static String resref(String s){check(s.matches("[ -~]{1,16}")&&!s.matches(".*[/\\\\:].*")&&!s.trim().isEmpty()&&!s.equals(".")&&!s.equals(".."),"Некорректный ResRef");return lower(s);}
}
