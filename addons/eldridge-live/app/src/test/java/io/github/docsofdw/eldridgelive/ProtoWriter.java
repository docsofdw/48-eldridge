package io.github.docsofdw.eldridgelive;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

/**
 * Test-only protobuf encoder: builds synthetic GTFS-realtime feeds in code, so the fixtures are readable and hold
 * no real trips. Only the wire types the reader has to handle: varint, 64-bit, length-delimited and 32-bit.
 */
final class ProtoWriter {
    private final ByteArrayOutputStream out = new ByteArrayOutputStream();

    ProtoWriter varint(int field, long value) {
        tag(field, 0);
        raw(value);
        return this;
    }

    ProtoWriter fixed64(int field, long value) {
        tag(field, 1);
        for (int i = 0; i < 8; i++) out.write((int) (value >>> (8 * i)) & 0xFF);
        return this;
    }

    ProtoWriter fixed32(int field, int value) {
        tag(field, 5);
        for (int i = 0; i < 4; i++) out.write((value >>> (8 * i)) & 0xFF);
        return this;
    }

    ProtoWriter string(int field, String value) {
        return bytes(field, value.getBytes(StandardCharsets.UTF_8));
    }

    ProtoWriter message(int field, ProtoWriter inner) {
        return bytes(field, inner.toBytes());
    }

    ProtoWriter bytes(int field, byte[] value) {
        tag(field, 2);
        raw(value.length);
        out.write(value, 0, value.length);
        return this;
    }

    byte[] toBytes() {
        return out.toByteArray();
    }

    private void tag(int field, int wire) {
        raw(((long) field << 3) | wire);
    }

    private void raw(long v) {
        while ((v & ~0x7FL) != 0) {
            out.write((int) ((v & 0x7F) | 0x80));
            v >>>= 7;
        }
        out.write((int) v);
    }

    // GTFS-realtime shapes (gtfs-realtime.proto field numbers), so a test reads as the feed it describes.

    static ProtoWriter feed(ProtoWriter... entities) {
        ProtoWriter header = new ProtoWriter().string(1, "2.0").varint(3, 1_765_000_000L);
        ProtoWriter feed = new ProtoWriter().message(1, header);
        for (ProtoWriter e : entities) feed.message(2, e);
        return feed;
    }

    /** A trip and its stops in order: {stopId, arrival epoch seconds} pairs, as strings and longs. */
    static ProtoWriter trip(String id, String route, Object... stops) {
        ProtoWriter descriptor = new ProtoWriter().string(1, id).string(5, route)
                // The NYCT extension on the trip descriptor, which the reader must step over.
                .message(1001, new ProtoWriter().string(1, "train-id").varint(2, 1).varint(3, 1));
        ProtoWriter update = new ProtoWriter().message(1, descriptor);
        for (int i = 0; i < stops.length; i += 2) {
            ProtoWriter event = new ProtoWriter().varint(2, (Long) stops[i + 1]);
            update.message(2, new ProtoWriter().string(4, (String) stops[i]).message(2, event).message(3, event));
        }
        return new ProtoWriter().string(1, id).message(3, update);
    }

    /** An alert: type is the MTA's Mercury alert_type (extension 1001, field 3), periods are {start, end} pairs. */
    static ProtoWriter alert(String id, String type, String header, long[] periods, String... entities) {
        ProtoWriter alert = new ProtoWriter();
        for (int i = 0; i < periods.length; i += 2) {
            ProtoWriter range = new ProtoWriter().varint(1, periods[i]);
            if (periods[i + 1] != 0) range.varint(2, periods[i + 1]);
            alert.message(1, range);
        }
        // Entities as "route/stop": "D/" a whole line, "/F12" one station, "J/J27" a line at a station.
        for (String e : entities) {
            String[] parts = e.split("/", -1);
            ProtoWriter selector = new ProtoWriter().string(1, "MTASBWY");
            if (!parts[0].isEmpty()) selector.string(2, parts[0]);
            if (!parts[1].isEmpty()) selector.string(5, parts[1]);
            alert.message(5, selector);
        }
        alert.message(10, new ProtoWriter()
                .message(1, new ProtoWriter().string(1, header).string(2, "en"))
                .message(1, new ProtoWriter().string(1, "<p>" + header + "</p>").string(2, "en-html")));
        if (type != null) {
            alert.message(1001, new ProtoWriter().varint(1, 1_765_000_000L).varint(2, 1_765_000_100L).string(3, type));
        }
        return new ProtoWriter().string(1, id).message(5, alert);
    }
}
