package lmedina.ACAS;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.function.BiConsumer;
import static java.lang.Float.parseFloat;
import static java.lang.Integer.parseInt;
import de.adesso.anki.Vehicle;
import de.adesso.anki.messages.LocalizationPositionUpdateMessage;
import lmedina.ACAS.VehicleData;

/**
 * Each instance both sends and listens on the same UDP port.
 * Run several copies (same machine or different machines on the same LAN)
 * Anki Cars will send signals to each other
 * 
 * @author Luis Medina <lmedina@oswego.edu>
 */
public class UDPTest implements AutoCloseable {
    private static final int PORT = 45678;
    private static final int MAX_PACKET = 1400;

    private static Vehicle vehicle;
    private static VehicleData vDB;

    private final String id = UUID.randomUUID().toString().substring(0, 4);
    private final BiConsumer<String, String> onMessage;
    private final DatagramSocket socket;
    private final InetAddress broadcastAddr;
    private volatile boolean running = true;

    public static Vehicle[] vehicleList = new Vehicle[5];

    public UDPTest(Vehicle v, BiConsumer<String, String> onMessage) throws Exception {
        this.vehicle = v;
        v.setUDPID(id);

        this.vDB = new VehicleData();
        this.onMessage = onMessage;
        this.broadcastAddr = InetAddress.getByName("255.255.255.255");
        socket = new DatagramSocket(null);
        socket.setReuseAddress(true);
        socket.setBroadcast(true);
        socket.bind(new InetSocketAddress(PORT));
        Thread t = new Thread(this::listen, "udp-listener-" + id);
        t.setDaemon(true);
        t.start();
    }

    public void sendCarInfo(LocalizationPositionUpdateMessage lpud, String direction) throws Exception {
        if (socket.isClosed()) return;                       // guard
        byte[] data = (id + "|" + this.vehicle.getAdvertisement().getModel() + "| \n" + lpud.toString() + direction).getBytes(StandardCharsets.UTF_8);
        socket.send(new DatagramPacket(data, data.length, broadcastAddr, PORT));
        //System.out.println("[" + this.vehicle.getAdvertisement().getModel() + "] " + pieceID);
    }
    // listen() and close() stay the same


    public String getId() { return id; }


    private void listen() {
        byte[] buf = new byte[MAX_PACKET + 100];
        while (running) {
            try {
                DatagramPacket p = new DatagramPacket(buf, buf.length);
                socket.receive(p);
                String msg = new String(p.getData(), 0, p.getLength(), StandardCharsets.UTF_8);
                int sep = msg.indexOf('|');
                if (sep < 0) continue;                       // not our protocol
                String sender = msg.substring(0, sep);
                //System.out.println(sender);
                if (sender.equals(id)) continue;             // ignore our own broadcasts
                onMessage.accept(sender, msg.substring(sep + 1));
                parseVehicleData(sender, msg);   // key by the SENDER (was our own id)
            } catch (Exception e) {
                if (running) e.printStackTrace();
            }
        }
    }

    @Override
    public void close() {
        running = false;
        socket.close();
    }

    private static void parseVehicleData(String id, String msg){
        VehicleData vDB = new VehicleData(); // fresh object per packet (the shared static one was stored under every key)
        //System.out.println(msg);
        int currentIndex = msg.indexOf("nId");//locatio"nID"
//        System.out.println("LocationID Index: " + currentIndex);
        int locationValue = parseInt(msg.substring(currentIndex+4, currentIndex+7).replaceAll("[^0-9]", ""));
//        System.out.println("LocationID Value: " + locationValue);
        vDB.setCarLocation(locationValue);

        currentIndex = msg.indexOf("eId");//roadpiec"eID"
//        System.out.println("Roadpiece Index: " + currentIndex);
        int roadpieceValue = Integer.valueOf(msg.substring(currentIndex+4, currentIndex+6).replaceAll("[^0-9]", ""));
//        System.out.println("Roadpiece Value: " + roadpieceValue);
        vDB.setCarRoadpiece(roadpieceValue);

        currentIndex = msg.indexOf("set");//offset
//        System.out.println("Offset Index: " + currentIndex);
        float offsetValue = parseFloat(msg.substring(currentIndex+4, currentIndex+9).replaceAll("[^0-9.-]", ""));
//        System.out.println("Offset Value: " + offsetValue);
        vDB.setCarOffset(offsetValue);

        currentIndex = msg.indexOf("eed");//sp"eed"
//        System.out.println("Speed Index: " + currentIndex);
        int speedValue = Integer.valueOf(msg.substring(currentIndex+4, currentIndex+7).replaceAll("[^0-9]", ""));
//        System.out.println("Speed Value: " + speedValue);
        vDB.setCarSpeed(speedValue);

        currentIndex = msg.indexOf("ction");//reve"rse"
        System.out.println("Direction Index: " + currentIndex);
        boolean direction = Boolean.parseBoolean(msg.substring(currentIndex+6, currentIndex+10));
        System.out.println("Direction Value: " + direction);
        vDB.setCarDirection(direction);

        // slot in the scanned lap + lap length, appended by ACAS when it calls sendCarInfo
        vDB.setRoadmapIndex(readInt(msg, "idx=", -1));
        vDB.setLap(readInt(msg, "lap=", 0));

        // A stopped car stops sending position updates, so ACAS also re-announces itself on a timer and states the
        // true speed (0 while waiting). It overrides the speed parsed above, which would otherwise be stale.
        int spd = readInt(msg, "spd=", -1);
        if (spd >= 0) vDB.setCarSpeed(spd);

        vDB.touch(); // remember WHEN we heard it, so the entry can expire

        vehicle.vehicleDatabase.put(id, vDB);
    }

    /** Reads the integer right after `key` (e.g. "idx=12") or returns fallback. */
    private static int readInt(String msg, String key, int fallback){
        int i = msg.indexOf(key);
        if (i < 0) return fallback;
        int start = i + key.length(), end = start;
        while (end < msg.length() && (Character.isDigit(msg.charAt(end)) || msg.charAt(end) == '-')) end++;
        try { return Integer.parseInt(msg.substring(start, end)); }
        catch (NumberFormatException e) { return fallback; }
    }

    public static void main(String[] args) throws Exception{
//        UDPTest udp = new UDPTest();
//        udp.openSocket();
    }

    

}