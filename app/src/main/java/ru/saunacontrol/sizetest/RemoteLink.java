package ru.saunacontrol.sizetest;

import java.io.*;
import java.net.*;
import java.security.*;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.json.JSONObject;

// MQTT 3.1.1 subset (clean session, exact-topic QoS 0).
// The public test broker receives only encrypted payloads and derived random topics.
final class RemoteLink {
    private static final SecureRandom rng=new SecureRandom();
    private Socket socket;
    private DataInputStream in;
    private OutputStream out;
    private String secret="",topic="";
    private long lastUse;
    private static final String[] BROKERS={"broker.emqx.io","test.mosquitto.org"};
    private int preferred=0, connectedBroker=-1;
    private static byte[] derive(String purpose,String secret)throws Exception{
        return MessageDigest.getInstance("SHA-256").digest(("sauna22:"+purpose+":"+secret).getBytes(StandardCharsets.US_ASCII));
    }
    private static String hex(byte[] b,int n){
        StringBuilder s=new StringBuilder();for(int i=0;i<n;i++)s.append(String.format(java.util.Locale.US,"%02x",b[i]&255));return s.toString();
    }
    static String fresh(){byte[] b=new byte[16];rng.nextBytes(b);return hex(b,16);}
    static byte[] seal(String secret,String text)throws Exception{
        byte[] iv=new byte[12];rng.nextBytes(iv);
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE,new SecretKeySpec(derive("request",secret),"AES"),new GCMParameterSpec(128,iv));
        byte[] encrypted=c.doFinal(text.getBytes(StandardCharsets.US_ASCII)),frame=Arrays.copyOf(iv,iv.length+encrypted.length);
        System.arraycopy(encrypted,0,frame,12,encrypted.length);return frame;
    }
    static String open(String secret,byte[] frame)throws Exception{
        if(frame.length<29||frame.length>1600)throw new IOException("frame");
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE,new SecretKeySpec(derive("response",secret),"AES"),new GCMParameterSpec(128,frame,0,12));
        return new String(c.doFinal(frame,12,frame.length-12),StandardCharsets.UTF_8);
    }
    void close(){try{if(socket!=null)socket.close();}catch(IOException ignored){}socket=null;connectedBroker=-1;}
    private static void string(DataOutputStream d,String s)throws IOException{
        byte[] b=s.getBytes(StandardCharsets.UTF_8);d.writeShort(b.length);d.write(b);
    }
    private void send(int type,byte[] body)throws IOException{
        out.write(type);int n=body.length;
        do{int b=n%128;n/=128;if(n>0)b|=128;out.write(b);}while(n>0);
        out.write(body);out.flush();
    }
    private static class Packet {int head;byte[] body;Packet(int h,byte[] b){head=h;body=b;}}
    private Packet receive()throws IOException{
        int head=in.readUnsignedByte(),n=0,m=1,b;
        for(int i=0;i<4;i++){b=in.readUnsignedByte();n+=(b&127)*m;if((b&128)==0){if(n>4096)throw new IOException("large packet");byte[] data=new byte[n];in.readFully(data);return new Packet(head,data);}m*=128;}
        throw new IOException("invalid packet");
    }
    private void connect(String key,int broker)throws Exception{
        long now=android.os.SystemClock.elapsedRealtime();
        if(socket!=null&&key.equals(secret)&&broker==connectedBroker&&now-lastUse<18000)return;
        close();secret=key;topic="sauna/22/"+hex(derive("topic",key),16);
        // No plaintext password, ID or telemetry leaves the phone.
        socket=new Socket();socket.connect(new InetSocketAddress(BROKERS[broker],1883),5000);socket.setSoTimeout(9000);
        in=new DataInputStream(socket.getInputStream());out=socket.getOutputStream();
        ByteArrayOutputStream buf=new ByteArrayOutputStream();DataOutputStream d=new DataOutputStream(buf);
        string(d,"MQTT");d.writeByte(4);d.writeByte(2);d.writeShort(20);string(d,"sauna22-a-"+fresh().substring(0,12));
        send(0x10,buf.toByteArray());
        Packet ack=receive();if(ack.head!=0x20||ack.body.length!=2||ack.body[1]!=0)throw new IOException("MQTT denied");
        buf.reset();d.writeShort(1);string(d,topic+"/a");d.writeByte(0);send(0x82,buf.toByteArray());
        ack=receive();if(ack.head!=0x90||ack.body.length!=3||ack.body[0]!=0||ack.body[1]!=1||ack.body[2]!=0)throw new IOException("subscribe");
        connectedBroker=broker;lastUse=now;
    }
    static final class Reply {final int code;final JSONObject json;Reply(int c,JSONObject j){code=c;json=j;}}
    Reply rpc(String key,String command)throws Exception{return rpc(key,command,fresh());}
    Reply rpc(String key,String command,String rid)throws Exception{
        // Retry only polling and pairing (same request ID). Never replay a mutation.
        boolean canRetry=command.equals("status")||command.equals("pair");
        Exception failure=null;int first=preferred;
        for(int i=0;i<(canRetry?BROKERS.length:1);i++){
            int candidate=(first+i)%BROKERS.length;
            try{
                Reply result=rpcOn(key,command,rid,candidate);
                preferred=candidate;return result;
            }catch(Exception e){failure=e;close();}
        }
        throw failure!=null?failure:new IOException("No broker");
    }
    private Reply rpcOn(String key,String command,String rid,int candidate)throws Exception{
        try{
            connect(key,candidate);
            byte[] frame=seal(key,rid+"|"+command);
            ByteArrayOutputStream buf=new ByteArrayOutputStream();DataOutputStream d=new DataOutputStream(buf);
            string(d,topic+"/q");d.write(frame);send(0x30,buf.toByteArray());
            long end=android.os.SystemClock.elapsedRealtime()+6000;
            while(android.os.SystemClock.elapsedRealtime()<end){
                socket.setSoTimeout((int)Math.max(1,end-android.os.SystemClock.elapsedRealtime()));
                Packet p=receive();
                if(p.head!=0x30||p.body.length<3)continue;
                int n=((p.body[0]&255)<<8)|(p.body[1]&255);
                if(n>p.body.length-2||!new String(p.body,2,n,StandardCharsets.UTF_8).equals(topic+"/a"))continue;
                String response;
                try{response=open(key,Arrays.copyOfRange(p.body,n+2,p.body.length));}catch(Exception ignored){continue;}
                String[] parts=response.split("[|]",3);
                if(parts.length!=3||!rid.equals(parts[0]))continue;
                lastUse=android.os.SystemClock.elapsedRealtime();
                return new Reply(Integer.parseInt(parts[1]),new JSONObject(parts[2]));
            }
            throw new SocketTimeoutException("controller");
        }catch(Exception e){close();throw e;}
    }
}
