import cz.powerwatch.offline.Protocol;
import cz.powerwatch.offline.I18n;
import java.time.*;
import java.util.*;

public final class ProtocolTest {
    static void check(boolean b,String name){if(!b)throw new AssertionError(name);System.out.println("PASS "+name);}
    public static void main(String[] args){
        long observed=0x6B27E440L;
        check(Protocol.hex(Protocol.setTime(observed,60,1,1)).equals("0E004010900201016B27E440003C96E83071"),"verified 9002 transmit from physical watch log");
        check(Protocol.hex(Protocol.readSettings()).equals("060040109124754D8015"),"9124 request");
        check(Protocol.hex(Protocol.ACK).equals("05000020008DEF02D2"),"ACK control");
        check(Protocol.isSuccess(Protocol.body(Protocol.hex("06004010E2009183912D"))),"verified success response and CRC");
        byte[] alternative=Protocol.hex("06004010E2009183912D");alternative[2]=0x50;
        check(Protocol.isSuccess(Protocol.body(alternative)),"data header flag variation with valid CRC");
        byte[] control=Protocol.hex("06004010E2009183912D");control[2]=0;control[3]=0x30;
        check(Protocol.isControlRequest(control)&&Protocol.validCrc(control),"control packet distinguished from data");
        boolean controlRejected=false;try{Protocol.body(control);}catch(IllegalArgumentException ex){controlRejected=true;}check(controlRejected,"control not interpreted as successful time response");
        Protocol.Receiver r=new Protocol.Receiver();
        check(r.add(Protocol.hex("2400401001016B27E048003C0034006106FE0000"))==null,"fragment 1 buffered");
        Protocol.Settings s=Protocol.settings(r.add(Protocol.hex("0060000000530009B52D0000001E0B15F8F67A33")));
        check(s.hourFormat==1&&s.units==1&&s.utcSeconds==0x6B27E048L&&s.offsetMinutes==60,"physical watch readback format/CRC");
        byte[] bad=Protocol.hex("06004010E2009183912D");bad[9]^=1;
        boolean rejected=false;try{Protocol.body(bad);}catch(IllegalArgumentException ex){rejected=true;}check(rejected,"bad CRC rejected");
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Prague"));
        check(Protocol.offsetAt(Instant.parse("2026-12-20T14:00:00Z").toEpochMilli())==60,"Czech winter +60 min");
        check(Protocol.offsetAt(Instant.parse("2026-07-20T14:00:00Z").toEpochMilli())==120,"Czech summer +120 min");
        check(Protocol.hex(Protocol.setTime(observed,-300,0,0)).substring(24,28).equals("FED4"),"signed negative timezone");
        check(Protocol.setTime(observed,60,1,1).length==18,"fits standard BLE write");
        check(Protocol.hex(Protocol.readSettings(true)).equals("06004010912240E8E3FC"),"legacy read-only command");
        byte[] legacy=new byte[31];legacy[0]=0;legacy[1]=0;legacy[2]=0x6B;legacy[3]=0x27;legacy[4]=(byte)0xE4;legacy[5]=0x40;legacy[6]=(byte)0xFE;legacy[7]=(byte)0xD4;
        Protocol.Settings other=Protocol.settings(legacy,true);
        check(other.utcSeconds==observed&&other.offsetMinutes==-300&&other.hourFormat==0&&other.units==0,"legacy 31-byte data with negative offset");
        long winter=Instant.parse("2026-12-20T14:00:00Z").toEpochMilli();
        check(Protocol.chooseOffset(other,true,winter)==-300,"preserve the actual offset of this watch");
        check(Protocol.chooseOffset(other,false,winter)==60,"use current phone offset");
        check(Protocol.hex(Protocol.setTime(observed,Protocol.chooseOffset(other,true,winter),other.hourFormat,other.units)).substring(12,16).equals("0000"),"preserve 12h/imperial settings");
        boolean invalid=false;legacy[6]=0x7F;try{Protocol.settings(legacy,true);}catch(IllegalArgumentException ex){invalid=true;}
        check(invalid,"reject invalid timezone before writing");
        check(Protocol.matchesWatchName("POWERWATCH 2")&&Protocol.matchesWatchName("Matrix PowerWatch 2 Pro")&&Protocol.matchesWatchName("PowerWatch2-Luxe"),"discover multiple watch name variants");
        check(!Protocol.matchesWatchName("POWERWATCH")&&!Protocol.matchesWatchName(null)&&!Protocol.matchesWatchName("Other Watch"),"do not match unrelated devices");
        check(I18n.english("Poslední ověřená synchronizace: dosud žádná").equals("Last verified sync: none yet"),"English UI");
        check(I18n.english("TX 9124 (čtení)").equals("TX 9124 (read)"),"English diagnostic log");
        check(I18n.english("Chyba Bluetooth: java.lang.IllegalArgumentException: Neplatná hlavička DTP: 1234").equals("Bluetooth error: java.lang.IllegalArgumentException: Invalid DTP header: 1234"),"English exceptions, unchanged data");

        check(Protocol.resolveFlag(1,0)==1&&Protocol.resolveFlag(0,1)==0,"explicit 24h/12h or metric/imperial choice overrides stored flag");
        check(Protocol.resolveFlag(Protocol.KEEP_EXISTING,0)==0&&Protocol.resolveFlag(Protocol.KEEP_EXISTING,1)==1,"keep existing flag");
        check(Protocol.hex(Protocol.setTime(observed,60,Protocol.resolveFlag(1,other.hourFormat),Protocol.resolveFlag(1,other.units))).equals("0E004010900201016B27E440003C96E83071"),"repair stored 0/0 with verified 1/1 packet");
        check(Protocol.matchesSettings(s,60,1,1)&&!Protocol.matchesSettings(other,60,1,1)&&!Protocol.matchesSettings(s,60,0,1),"readback checks selected flags and time zone");
        check(I18n.english("FORMÁT ČASU A JEDNOTKY").equals("TIME FORMAT AND UNITS")&&I18n.english("Zachovat").equals("Keep existing"),"English format selection");
    }
}
