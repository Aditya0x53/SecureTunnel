package com.securetunnel.shared;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/**
 * Defines the framed multiplexing protocol for SecureTunnel.
 *
 * Wire format per frame:
 *   4 bytes : body length  (big-endian int — covers type + streamId + payload)
 *   1 byte  : frame type
 *   4 bytes : stream ID    (big-endian int)
 *   N bytes : payload      (variable, depends on frame type)
 *
 * Frame Types:
 *   0x00 OPEN         — open a new stream (payload: hostLen(2) + host + port(2))
 *   0x01 DATA         — application data
 *   0x02 CLOSE        — close a stream
 *   0x03 PING         — keep-alive
 *   0x04 AUTH         — authentication request  (payload: uLen(2) + user + pLen(2) + pass)
 *   0x05 AUTH_RESPONSE — authentication result   (payload: success(1) + msgLen(2) + msg)
 */
public class MultiplexProtocol {

    // Frame Types
    public static final byte FRAME_TYPE_OPEN          = 0x00;
    public static final byte FRAME_TYPE_DATA          = 0x01;
    public static final byte FRAME_TYPE_CLOSE         = 0x02;
    public static final byte FRAME_TYPE_PING          = 0x03;
    public static final byte FRAME_TYPE_AUTH          = 0x04;
    public static final byte FRAME_TYPE_AUTH_RESPONSE = 0x05;

    // Header component sizes
    public static final int LENGTH_FIELD_SIZE    = 4;
    public static final int TYPE_FIELD_SIZE      = 1;
    public static final int STREAM_ID_FIELD_SIZE = 4;
    /** Size of the body header that appears AFTER the length prefix (type + streamId). */
    public static final int BODY_HEADER_SIZE     = TYPE_FIELD_SIZE + STREAM_ID_FIELD_SIZE; // 5
    /** Total on-wire header size (length prefix + type + streamId). */
    public static final int HEADER_SIZE          = LENGTH_FIELD_SIZE + BODY_HEADER_SIZE;   // 9

    // ---------------------------------------------------------------
    //  Frame data class
    // ---------------------------------------------------------------

    public static class Frame {

        private final byte type;
        private final int streamId;
        private final byte[] payload;

        public Frame(byte type, int streamId, byte[] payload) {
            this.type = type;
            this.streamId = streamId;
            this.payload = payload != null ? payload : new byte[0];
        }

        public byte   getType()     { return type; }
        public int    getStreamId() { return streamId; }
        public byte[] getPayload()  { return payload; }

        // ---------- serialization ----------

        /**
         * Serializes the frame to bytes ready for transmission.
         * Layout: bodyLength(4) | type(1) | streamId(4) | payload(N)
         * where bodyLength = 1 + 4 + payload.length
         */
        public byte[] serialize() {
            int payloadLen = payload.length;
            int bodyLen    = BODY_HEADER_SIZE + payloadLen;   // type(1) + streamId(4) + payload
            byte[] result  = new byte[LENGTH_FIELD_SIZE + bodyLen];

            // body length (big-endian)
            result[0] = (byte) ((bodyLen >> 24) & 0xFF);
            result[1] = (byte) ((bodyLen >> 16) & 0xFF);
            result[2] = (byte) ((bodyLen >>  8) & 0xFF);
            result[3] = (byte) ( bodyLen        & 0xFF);

            // type
            result[4] = type;

            // stream ID (big-endian)
            result[5] = (byte) ((streamId >> 24) & 0xFF);
            result[6] = (byte) ((streamId >> 16) & 0xFF);
            result[7] = (byte) ((streamId >>  8) & 0xFF);
            result[8] = (byte) ( streamId        & 0xFF);

            // payload
            if (payloadLen > 0) {
                System.arraycopy(payload, 0, result, HEADER_SIZE, payloadLen);
            }
            return result;
        }

        /**
         * Writes this frame to the given output stream (thread-safe when externally synchronized).
         */
        public void writeTo(OutputStream out) throws IOException {
            byte[] data = serialize();
            out.write(data);
            out.flush();
        }

        // ---------- reading ----------

        /**
         * Reads one complete frame from the input stream (blocking).
         * @return the parsed Frame, or null on EOF
         */
        public static Frame readFrom(InputStream in) throws IOException {
            DataInputStream dis = (in instanceof DataInputStream)
                    ? (DataInputStream) in
                    : new DataInputStream(in);

            // Read 4-byte body length
            int first = dis.read();
            if (first == -1) return null; // EOF
            byte[] lenBuf = new byte[4];
            lenBuf[0] = (byte) first;
            dis.readFully(lenBuf, 1, 3);
            int bodyLen = ((lenBuf[0] & 0xFF) << 24) |
                          ((lenBuf[1] & 0xFF) << 16) |
                          ((lenBuf[2] & 0xFF) <<  8) |
                          ( lenBuf[3] & 0xFF);

            if (bodyLen < BODY_HEADER_SIZE || bodyLen > 64 * 1024) {
                throw new IOException("Invalid frame body length: " + bodyLen);
            }

            // Read full body
            byte[] body = new byte[bodyLen];
            dis.readFully(body);

            byte frameType = body[0];
            int  sid = ((body[1] & 0xFF) << 24) |
                       ((body[2] & 0xFF) << 16) |
                       ((body[3] & 0xFF) <<  8) |
                       ( body[4] & 0xFF);

            byte[] payload = new byte[bodyLen - BODY_HEADER_SIZE];
            System.arraycopy(body, BODY_HEADER_SIZE, payload, 0, payload.length);

            return new Frame(frameType, sid, payload);
        }

        // ---------- factory helpers ----------

        public static Frame createOpenFrame(int streamId, String host, int port) {
            byte[] hostBytes = host.getBytes(StandardCharsets.UTF_8);
            byte[] payload = new byte[2 + hostBytes.length + 2];
            payload[0] = (byte) ((hostBytes.length >> 8) & 0xFF);
            payload[1] = (byte) ( hostBytes.length       & 0xFF);
            System.arraycopy(hostBytes, 0, payload, 2, hostBytes.length);
            payload[2 + hostBytes.length]     = (byte) ((port >> 8) & 0xFF);
            payload[2 + hostBytes.length + 1] = (byte) ( port       & 0xFF);
            return new Frame(FRAME_TYPE_OPEN, streamId, payload);
        }

        public static Frame createDataFrame(int streamId, byte[] data) {
            return new Frame(FRAME_TYPE_DATA, streamId, data);
        }

        public static Frame createCloseFrame(int streamId) {
            return new Frame(FRAME_TYPE_CLOSE, streamId, new byte[0]);
        }

        public static Frame createPingFrame(int streamId) {
            long ts = System.currentTimeMillis();
            byte[] payload = new byte[8];
            for (int i = 7; i >= 0; i--) { payload[i] = (byte)(ts & 0xFF); ts >>= 8; }
            return new Frame(FRAME_TYPE_PING, streamId, payload);
        }

        /**
         * Creates an AUTH frame carrying username and password.
         */
        public static Frame createAuthFrame(int streamId, String username, String password) {
            byte[] uBytes = username.getBytes(StandardCharsets.UTF_8);
            byte[] pBytes = password.getBytes(StandardCharsets.UTF_8);
            byte[] payload = new byte[2 + uBytes.length + 2 + pBytes.length];
            int off = 0;
            payload[off++] = (byte) ((uBytes.length >> 8) & 0xFF);
            payload[off++] = (byte) ( uBytes.length       & 0xFF);
            System.arraycopy(uBytes, 0, payload, off, uBytes.length); off += uBytes.length;
            payload[off++] = (byte) ((pBytes.length >> 8) & 0xFF);
            payload[off++] = (byte) ( pBytes.length       & 0xFF);
            System.arraycopy(pBytes, 0, payload, off, pBytes.length);
            return new Frame(FRAME_TYPE_AUTH, streamId, payload);
        }

        /**
         * Parses an AUTH frame payload → {username, password}.
         */
        public static String[] parseAuthPayload(byte[] payload) {
            int off = 0;
            int uLen = ((payload[off] & 0xFF) << 8) | (payload[off + 1] & 0xFF); off += 2;
            String user = new String(payload, off, uLen, StandardCharsets.UTF_8); off += uLen;
            int pLen = ((payload[off] & 0xFF) << 8) | (payload[off + 1] & 0xFF); off += 2;
            String pass = new String(payload, off, pLen, StandardCharsets.UTF_8);
            return new String[]{user, pass};
        }

        /**
         * Creates an AUTH_RESPONSE frame.
         */
        public static Frame createAuthResponseFrame(int streamId, boolean success, String message) {
            byte[] msgBytes = message.getBytes(StandardCharsets.UTF_8);
            byte[] payload = new byte[1 + 2 + msgBytes.length];
            payload[0] = (byte) (success ? 1 : 0);
            payload[1] = (byte) ((msgBytes.length >> 8) & 0xFF);
            payload[2] = (byte) ( msgBytes.length       & 0xFF);
            System.arraycopy(msgBytes, 0, payload, 3, msgBytes.length);
            return new Frame(FRAME_TYPE_AUTH_RESPONSE, streamId, payload);
        }

        /**
         * Parses an AUTH_RESPONSE payload → {Boolean success, String message}.
         */
        public static Object[] parseAuthResponsePayload(byte[] payload) {
            boolean success = payload[0] == 1;
            int msgLen = ((payload[1] & 0xFF) << 8) | (payload[2] & 0xFF);
            String msg = new String(payload, 3, msgLen, StandardCharsets.UTF_8);
            return new Object[]{success, msg};
        }

        /**
         * Parses an OPEN frame payload → {String host, Integer port}.
         */
        public static Object[] parseOpenPayload(byte[] payload) {
            int hostLen = ((payload[0] & 0xFF) << 8) | (payload[1] & 0xFF);
            String host = new String(payload, 2, hostLen, StandardCharsets.UTF_8);
            int port = ((payload[2 + hostLen] & 0xFF) << 8) | (payload[2 + hostLen + 1] & 0xFF);
            return new Object[]{host, port};
        }
    }
}
