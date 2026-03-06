import java.io.*;
import java.net.*;
import java.util.*;

public class Sender {
    public static void main(String[] args) {
        if (args.length < 5) {
            System.out.println("Usage: java Sender <rcv_ip> <rcv_data_port> <sender_ack_port> <input_file> <timeout_ms> [window_size]");
            return;
        }

        try {
            InetAddress rcvIP = InetAddress.getByName(args[0]);
            int rcvPort = Integer.parseInt(args[1]);
            int ackPort = Integer.parseInt(args[2]);
            File file = new File(args[3]);
            int timeout = Integer.parseInt(args[4]);
            int windowSize = (args.length == 6) ? Integer.parseInt(args[5]) : 1;

            DatagramSocket socket = new DatagramSocket(ackPort);
            socket.setSoTimeout(timeout);

            // Phase 1: Handshake
            long startTime = System.currentTimeMillis();
            performHandshake(socket, rcvIP, rcvPort);

            // Phase 2: Data Transfer
            List<DSPacket> allPackets = preparePackets(file);
            sendData(socket, rcvIP, rcvPort, allPackets, windowSize);

            // Phase 3: Teardown
            int eotSeq = (allPackets.size() > 0) ? (allPackets.get(allPackets.size()-1).getSeqNum() + 1) % 128 : 1;
            performTeardown(socket, rcvIP, rcvPort, eotSeq);

            double duration = (System.currentTimeMillis() - startTime) / 1000.0;
            System.out.printf("Total Transmission Time: %.2f seconds\n", duration);
            socket.close();

        } catch (Exception e) { System.out.println(e.getMessage()); }
    }

    private static void sendData(DatagramSocket socket, InetAddress ip, int port, List<DSPacket> packets, int N) throws Exception {
        int base = 0;
        int nextSeq = 0;
        int timeoutCount = 0;
        int lastBase = -1;

        while (base < packets.size()) {
            // Send packets in window
            List<DSPacket> toSend = new ArrayList<>();
            while (nextSeq < base + N && nextSeq < packets.size()) {
                toSend.add(packets.get(nextSeq));
                nextSeq++;
            }

            // GBN Chaos: Permute groups of 4
            for (int i = 0; i < toSend.size(); i += 4) {
                int end = Math.min(i + 4, toSend.size());
                List<DSPacket> sub = toSend.subList(i, end);
                List<DSPacket> permuted = ChaosEngine.permutePackets(new ArrayList<>(sub));
                for (DSPacket p : permuted) {
                    byte[] d = p.toBytes();
                    socket.send(new DatagramPacket(d, d.length, ip, port));
                }
            }

            try {
                byte[] buf = new byte[128];
                DatagramPacket p = new DatagramPacket(buf, buf.length);
                socket.receive(p);
                DSPacket ack = new DSPacket(p.getData());
                
                // Advance base using cumulative ACK logic
                int receivedAck = ack.getSeqNum();
                int newBase = findPacketIndex(packets, receivedAck, base);
                if (newBase >= base) {
                    base = newBase + 1;
                    timeoutCount = 0; // Reset on progress
                }
            } catch (SocketTimeoutException e) {
                if (base == lastBase) timeoutCount++;
                else { timeoutCount = 1; lastBase = base; }
                
                if (timeoutCount >= 3) throw new Exception("Unable to transfer file.");
                nextSeq = base; // Go back to base
            }
        }
    }

    private static int findPacketIndex(List<DSPacket> packets, int seq, int start) {
        for (int i = start; i < packets.size(); i++) {
            if (packets.get(i).getSeqNum() == seq) return i;
        }
        return -1;
    }

    private static List<DSPacket> preparePackets(File file) throws Exception {
        List<DSPacket> list = new ArrayList<>();
        FileInputStream fis = new FileInputStream(file);
        byte[] buffer = new byte[124];
        int bytesRead;
        int seq = 1;
        while ((bytesRead = fis.read(buffer)) != -1) {
            byte[] data = Arrays.copyOf(buffer, bytesRead);
            list.add(new DSPacket(DSPacket.TYPE_DATA, seq++, data));
            seq %= 128;
        }
        fis.close();
        return list;
    }

    private static void performHandshake(DatagramSocket s, InetAddress ip, int p) throws Exception {
        DSPacket sot = new DSPacket(DSPacket.TYPE_SOT, 0, null);
        byte[] d = sot.toBytes();
        while (true) {
            s.send(new DatagramPacket(d, d.length, ip, p));
            try {
                byte[] rb = new byte[128];
                DatagramPacket rp = new DatagramPacket(rb, rb.length);
                s.receive(rp);
                if (new DSPacket(rp.getData()).getSeqNum() == 0) break;
            } catch (SocketTimeoutException e) {}
        }
    }

    private static void performTeardown(DatagramSocket s, InetAddress ip, int p, int seq) throws Exception {
        DSPacket eot = new DSPacket(DSPacket.TYPE_EOT, seq, null);
        byte[] d = eot.toBytes();
        while (true) {
            s.send(new DatagramPacket(d, d.length, ip, p));
            try {
                byte[] rb = new byte[128];
                DatagramPacket rp = new DatagramPacket(rb, rb.length);
                s.receive(rp);
                if (new DSPacket(rp.getData()).getSeqNum() == seq) break;
            } catch (SocketTimeoutException e) {}
        }
    }
}