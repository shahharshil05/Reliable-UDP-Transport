import java.io.*;
import java.net.*;
import java.util.*;

public class Receiver {
    public static void main(String[] args) {
        if (args.length != 5) {
            System.out.println("Usage: java Receiver <sender_ip> <sender_ack_port> <rcv_data_port> <output_file> <RN>");
            return;
        }

        try {
            InetAddress senderIP = InetAddress.getByName(args[0]);
            int senderAckPort = Integer.parseInt(args[1]);
            int rcvDataPort = Integer.parseInt(args[2]);
            String outputFile = args[3];
            int rn = Integer.parseInt(args[4]);

            DatagramSocket socket = new DatagramSocket(rcvDataPort);
            FileOutputStream fos = new FileOutputStream(outputFile);
            
            int expectedSeq = 0;
            int ackCount = 0;
            TreeMap<Integer, byte[]> buffer = new TreeMap<>();
            boolean transferComplete = false;

            System.out.println("Receiver started. Listening on port " + rcvDataPort);

            while (!transferComplete) {
                byte[] receiveBuffer = new byte[DSPacket.MAX_PACKET_SIZE];
                DatagramPacket receivePacket = new DatagramPacket(receiveBuffer, receiveBuffer.length);
                socket.receive(receivePacket);

                DSPacket packet = new DSPacket(receivePacket.getData());
                int seq = packet.getSeqNum();
                byte type = packet.getType();

                if (type == DSPacket.TYPE_SOT && seq == 0) {
                    sendAck(socket, senderIP, senderAckPort, 0, ++ackCount, rn);
                    expectedSeq = 1;
                } else if (type == DSPacket.TYPE_DATA) {
                    // Buffering logic for GBN
                    if (isWithinWindow(seq, expectedSeq)) {
                        buffer.put(seq, packet.getPayload());
                        // Deliver in-order
                        while (buffer.containsKey(expectedSeq)) {
                            fos.write(buffer.get(expectedSeq));
                            buffer.remove(expectedSeq);
                            expectedSeq = (expectedSeq + 1) % 128;
                        }
                    }
                    // Cumulative ACK: largest contiguous in-order delivered
                    int ackVal = (expectedSeq + 127) % 128; 
                    sendAck(socket, senderIP, senderAckPort, ackVal, ++ackCount, rn);
                } else if (type == DSPacket.TYPE_EOT) {
                    sendAck(socket, senderIP, senderAckPort, seq, ++ackCount, rn);
                    transferComplete = true;
                }
            }
            fos.close();
            socket.close();
            System.out.println("Transfer complete. File saved to " + outputFile);
        } catch (Exception e) { e.printStackTrace(); }
    }

    private static void sendAck(DatagramSocket s, InetAddress ip, int port, int seq, int count, int rn) throws Exception {
        if (!ChaosEngine.shouldDrop(count, rn)) {
            DSPacket ack = new DSPacket(DSPacket.TYPE_ACK, seq, null);
            byte[] data = ack.toBytes();
            s.send(new DatagramPacket(data, data.length, ip, port));
            System.out.println("Sent ACK: " + seq);
        } else {
            System.out.println("ChaosEngine: Dropped ACK " + seq);
        }
    }

    private static boolean isWithinWindow(int seq, int base) {
        // Window is size N, but GBN receiver accepts packets forward
        for (int i = 0; i < 128; i++) {
            if ((base + i) % 128 == seq) return i < 128; 
        }
        return false;
    }
}