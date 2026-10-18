package com.securetunnel.shared;

/**
 * Defines the framed multiplexing protocol for SecureTunnel.
 *
 * Protocol Format:
 * Each frame consists of:
 * - 4 bytes: Frame length (big-endian int, excluding this length field)
 * - 1 byte: Frame type
 * - 4 bytes: Stream ID (big-endian int)
 * - N bytes: Payload (variable length based on frame type)
 *
 * Frame Types:
 * 0x00 - OPEN: Request to open a new stream
 *          Payload: targetHostLength (2 bytes, big-endian short) + targetHostBytes + targetPort (2 bytes, big-endian short)
 *
 * 0x01 - DATA: Application data payload
 *          Payload: raw application data
 *
 * 0x02 - CLOSE: Request to close a stream
 *          Payload: none (or could include error code)
 *
 * 0x03 - PING: Keep-alive frame
 *          Payload: timestamp (8 bytes, big-endian long) or empty for simple ping
 */
public class MultiplexProtocol {

    // Frame Types
    public static final byte FRAME_TYPE_OPEN = 0x00;
    public static final byte FRAME_TYPE_DATA = 0x01;
    public static final byte FRAME_TYPE_CLOSE = 0x02;
    public static final byte FRAME_TYPE_PING = 0x03;

    // Frame Constants
    public static final int LENGTH_FIELD_SIZE = 4; // bytes
    public static final int TYPE_FIELD_SIZE = 1;   // byte
    public static final int STREAM_ID_FIELD_SIZE = 4; // bytes
    public static final int HEADER_SIZE = LENGTH_FIELD_SIZE + TYPE_FIELD_SIZE + STREAM_ID_FIELD_SIZE;

    /**
     * Represents a multiplexed frame.
     */
    public static class Frame {
        private final byte type;
        private final int streamId;
        private final byte[] payload;

        public Frame(byte type, int streamId, byte[] payload) {
            this.type = type;
            this.streamId = streamId;
            this.payload = payload;
        }

        public byte getType() {
            return type;
        }

        public int getStreamId() {
            return streamId;
        }

        public byte[] getPayload() {
            return payload;
        }

        /**
         * Serializes the frame to bytes for transmission.
         * @return byte array containing the framed data ready for transmission
         */
        public byte[] serialize() {
            int payloadLength = payload != null ? payload.length : 0;
            int totalLength = HEADER_SIZE + payloadLength;

            byte[] result = new byte[totalLength];

            // Write length (big-endian)
            result[0] = (byte) ((payloadLength >> 24) & 0xFF);
            result[1] = (byte) ((payloadLength >> 16) & 0xFF);
            result[2] = (byte) ((payloadLength >> 8) & 0xFF);
            result[3] = (byte) (payloadLength & 0xFF);

            // Write type
            result[4] = type;

            // Write stream ID (big-endian)
            result[5] = (byte) ((streamId >> 24) & 0xFF);
            result[6] = (byte) ((streamId >> 16) & 0xFF);
            result[7] = (byte) ((streamId >> 8) & 0xFF);
            result[8] = (byte) (streamId & 0xFF);

            // Write payload
            if (payload != null && payload.length > 0) {
                System.arraycopy(payload, 0, result, HEADER_SIZE, payload.length);
            }

            return result;
        }

        /**
         * Creates an OPEN frame for requesting a new stream to a target host:port.
         * @param streamId ID for the new stream
         * @param targetHost Target hostname
         * @param targetPort Target port
         * @return Frame containing the OPEN request
         */
        public static Frame createOpenFrame(int streamId, String targetHost, int targetPort) throws Exception {
            byte[] hostBytes = targetHost.getBytes(java.nio.charset.StandardCharsets.UTF_8);
            if (hostBytes.length > 65535) {
                throw new IllegalArgumentException("Hostname too long: " + hostBytes.length + " bytes");
            }

            byte[] payload = new byte[2 + hostBytes.length + 2]; // host length (2) + host bytes + port (2)

            // Write host length (big-endian short)
            payload[0] = (byte) ((hostBytes.length >> 8) & 0xFF);
            payload[1] = (byte) (hostBytes.length & 0xFF);

            // Write host bytes
            System.arraycopy(hostBytes, 0, payload, 2, hostBytes.length);

            // Write port (big-endian short)
            payload[2 + hostBytes.length] = (byte) ((targetPort >> 8) & 0xFF);
            payload[2 + hostBytes.length + 1] = (byte) (targetPort & 0xFF);

            return new Frame(FRAME_TYPE_OPEN, streamId, payload);
        }

        /**
         * Creates a DATA frame for transmitting application data.
         * @param streamId ID of the stream to send data on
         * @param data Application data to transmit
         * @return Frame containing the data
         */
        public static Frame createDataFrame(int streamId, byte[] data) {
            return new Frame(FRAME_TYPE_DATA, streamId, data);
        }

        /**
         * Creates a CLOSE frame for closing a stream.
         * @param streamId ID of the stream to close
         * @return Frame containing the CLOSE request
         */
        public static Frame createCloseFrame(int streamId) {
            return new Frame(FRAME_TYPE_CLOSE, streamId, new byte[0]);
        }

        /**
         * Creates a PING frame for keep-alive.
         * @param streamId ID of the stream to ping (0 for connection-level ping)
         * @return Frame containing the PING request
         */
        public static Frame createPingFrame(int streamId) {
            return new Frame(FRAME_TYPE_PING, streamId, new byte[0]);
        }

        /**
         * Parses an OPEN frame payload to extract target host and port.
         * @param payload Payload from an OPEN frame
         * @return Array where [0] = host (String), [1] = port (int)
         * @throws Exception if payload is malformed
         */
        public static Object[] parseOpenPayload(byte[] payload) throws Exception {
            if (payload.length < 4) {
                throw new IllegalArgumentException("OPEN payload too short");
            }

            // Extract host length (big-endian short)
            int hostLength = ((payload[0] & 0xFF) << 8) | (payload[1] & 0xFF);

            if (payload.length < 4 + hostLength + 2) {
                throw new IllegalArgumentException("OPEN payload too short for host of length " + hostLength);
            }

            // Extract host bytes
            byte[] hostBytes = new byte[hostLength];
            System.arraycopy(payload, 2, hostBytes, 0, hostLength);
            String host = new String(hostBytes, java.nio.charset.StandardCharsets.UTF_8);

            // Extract port (big-endian short)
            int port = ((payload[2 + hostLength] & 0xFF) << 8) | (payload[2 + hostLength + 1] & 0xFF);

            return new Object[]{host, port};
        }
    }
}