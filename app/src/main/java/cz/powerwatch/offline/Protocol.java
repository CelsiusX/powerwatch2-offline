package cz.powerwatch.offline;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.TimeZone;
import java.util.Locale;
import java.util.zip.CRC32;

/** Local, documented-by-observation PowerWatch 2 commands. No cloud protocol. */
public final class Protocol {
    private Protocol() {}
    public static final byte[] ACK = hex("05000020008DEF02D2");
    public static final int SUCCESS = 0xE200;
    public static final int KEEP_EXISTING=-1;
    public static int normalizedChoice(int choice) {return choice==0||choice==1||choice==KEEP_EXISTING?choice:1;}
    public static int resolveFlag(int choice,int existing) {
        if(existing!=0&&existing!=1)throw new IllegalArgumentException("Neznámý formát jednotek");
        if(choice==KEEP_EXISTING)return existing;
        if(choice!=0&&choice!=1)throw new IllegalArgumentException("Neplatné jednotky");
        return choice;
    }
    public static boolean matchesSettings(Settings actual,int expectedOffset,int expectedHour,int expectedUnits) {
        return actual!=null&&actual.offsetMinutes==expectedOffset&&actual.hourFormat==expectedHour&&actual.units==expectedUnits;
    }

    public static byte[] readSettings() { return readSettings(false); }
    public static byte[] readSettings(boolean legacy) { return frame(legacy?0x9122:0x9124, new byte[0]); }
    public static boolean matchesWatchName(String name) {
        if(name==null)return false;
        String norm=name.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]","");
        return norm.startsWith("POWERWATCH2")||norm.startsWith("MATRIXPOWERWATCH2");
    }
    public static int chooseOffset(Settings settings,boolean watchZone,long now) {
        if(settings==null)throw new IllegalArgumentException("Chybí ověřené nastavení hodinek.");
        return watchZone?settings.offsetMinutes:offsetAt(now);
    }

    /** The verified, short 18-byte command. Do not send the longer profile write. */
    public static byte[] setTime(long utcSeconds, int offsetMinutes, int hourFormat, int units) {
        if (utcSeconds < 0 || utcSeconds > 0xFFFFFFFFL) throw new IllegalArgumentException("Čas mimo rozsah hodinek");
        if (offsetMinutes < -840 || offsetMinutes > 840) throw new IllegalArgumentException("Neplatné časové pásmo");
        if ((hourFormat != 0 && hourFormat != 1) || (units != 0 && units != 1)) throw new IllegalArgumentException("Neplatné jednotky");
        byte[] payload = ByteBuffer.allocate(8).order(ByteOrder.BIG_ENDIAN)
                .put((byte)hourFormat).put((byte)units).putInt((int)utcSeconds).putShort((short)offsetMinutes).array();
        return frame(0x9002, payload);
    }

    public static int offsetAt(long millis) { return TimeZone.getDefault().getOffset(millis) / 60000; }

    public static byte[] frame(int command, byte[] payload) {
        byte[] out = new byte[10 + payload.length];
        ByteBuffer b = ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN);
        b.putShort((short)(6 + payload.length)); b.putShort((short)0x1040);
        b.order(ByteOrder.BIG_ENDIAN).putShort((short)command).put(payload);
        CRC32 crc = new CRC32(); crc.update(out, 4, 2 + payload.length);
        b.order(ByteOrder.LITTLE_ENDIAN).putInt((int)crc.getValue());
        return out;
    }

    public static byte[] hex(String s) {
        String clean = s.replaceAll("[\\s:-]", "");
        if ((clean.length() & 1) != 0) throw new IllegalArgumentException("hex length");
        byte[] b = new byte[clean.length()/2];
        for (int i=0; i<b.length; i++) b[i] = (byte)Integer.parseInt(clean.substring(i*2, i*2+2),16);
        return b;
    }
    public static String hex(byte[] data) {
        final char[] table="0123456789ABCDEF".toCharArray();
        StringBuilder s=new StringBuilder(data.length*2);
        for (byte b:data) { int n=b&255; s.append(table[n>>>4]).append(table[n&15]); }
        return s.toString();
    }
    public static int length(byte[] data) {
        if (data.length < 4) return -1;
        int n=(data[0]&255)|((data[1]&255)<<8);
        if (n<4 || n>256 || (data[3]&0xF0)!=0x10) throw new IllegalArgumentException("Neplatná hlavička DTP: "+hex(Arrays.copyOf(data,4)));
        return n+4;
    }
    /** Control message used by the watch to request another acknowledgement. */
    public static boolean isControlRequest(byte[] packet) {
        return packet.length==10 && packet[0]==6 && packet[1]==0 && packet[2]==0 && packet[3]==0x30;
    }
    public static boolean validCrc(byte[] packet) {
        if(packet.length<8) return false;
        CRC32 crc=new CRC32();crc.update(packet,4,packet.length-8);
        long given=Integer.toUnsignedLong(ByteBuffer.wrap(packet,packet.length-4,4).order(ByteOrder.LITTLE_ENDIAN).getInt());
        return crc.getValue()==given;
    }
    public static byte[] body(byte[] packet) {
        if (length(packet)!=packet.length) throw new IllegalArgumentException("Neplatná délka DTP");
        if (!validCrc(packet)) throw new IllegalArgumentException("Nesouhlasí CRC32 odpovědi");
        return Arrays.copyOfRange(packet,4,packet.length-4);
    }
    public static boolean isSuccess(byte[] b) { return b.length==2 && (b[0]&255)==0xE2 && b[1]==0; }

    public static final class Settings {
        public final int hourFormat, units, offsetMinutes;
        public final long utcSeconds;
        Settings(byte[] b,boolean legacy) {
            if (b.length!=(legacy?31:32)) throw new IllegalArgumentException("Nepodporovaný formát nastavení ("+b.length+" B)");
            hourFormat=b[0]&255; units=b[1]&255;
            if (hourFormat>1 || units>1) throw new IllegalArgumentException("Neznámý formát jednotek");
            ByteBuffer bb=ByteBuffer.wrap(b).order(ByteOrder.BIG_ENDIAN);
            utcSeconds=Integer.toUnsignedLong(bb.getInt(2)); offsetMinutes=bb.getShort(6);
            if(offsetMinutes < -840 || offsetMinutes > 840)throw new IllegalArgumentException("Neplatné časové pásmo hodinek");
        }
    }
    public static Settings settings(byte[] body) { return settings(body,false); }
    public static Settings settings(byte[] body,boolean legacy) { return new Settings(body,legacy); }

    /** Reassemble a response split over GATT notifications. A command has one response. */
    public static final class Receiver {
        private byte[] data=new byte[0];
        public void reset() { data=new byte[0]; }
        public boolean isEmpty() { return data.length==0; }
        public byte[] add(byte[] fragment) {
            if (fragment==null || fragment.length==0 || data.length+fragment.length>260) throw new IllegalArgumentException("Neplatný fragment DTP");
            int old=data.length;
            data=Arrays.copyOf(data,old+fragment.length);
            System.arraycopy(fragment,0,data,old,fragment.length);
            int want=length(data);
            if (want<0 || data.length<want) return null;
            if (data.length!=want) throw new IllegalArgumentException("Neočekávaná data za DTP paketem");
            byte[] result=body(data); reset(); return result;
        }
    }
}
