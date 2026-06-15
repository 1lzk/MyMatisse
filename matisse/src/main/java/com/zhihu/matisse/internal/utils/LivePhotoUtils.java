
package com.zhihu.matisse.internal.utils;

import android.content.ContentResolver;
import android.net.Uri;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

public final class LivePhotoUtils {

    private static final String TAG = "LivePhotoUtils";

    private static final int HEADER_READ_SIZE = 64 * 1024; // 64KB

    private static final String GOOGLE_MOTION_PHOTO_NS = "http://ns.google.com/photos/1.0/video/";
    private static final String SAMSUNG_MOTION_PHOTO_NS = "http://ns.samsung.com/1.0/";
    private static final String MOTION_PHOTO_MARKER = "MotionPhoto";
    private static final String EMBEDDED_VIDEO_MARKER = "EmbeddedVideoType";
    private static final String MICRO_VIDEO_MARKER = "MicroVideo";

    private LivePhotoUtils() {
        throw new AssertionError("oops! the utility class is about to be instantiated...");
    }

    public static boolean isLivePhoto(ContentResolver resolver, Uri uri) {
        if (resolver == null || uri == null) {
            return false;
        }

        InputStream is = null;
        try {
            is = resolver.openInputStream(uri);
            if (is == null) {
                return false;
            }

            byte[] header = readBytes(is, HEADER_READ_SIZE);
            if (header == null || header.length == 0) {
                return false;
            }

            if (!isJpeg(header)) {
                return false;
            }

            String headerStr = new String(header, "UTF-8");

            if (headerStr.contains(GOOGLE_MOTION_PHOTO_NS)) {
                return true;
            }

            if (headerStr.contains(SAMSUNG_MOTION_PHOTO_NS)
                    && headerStr.contains(EMBEDDED_VIDEO_MARKER)) {
                return true;
            }

            if (headerStr.contains(MOTION_PHOTO_MARKER)) {
                return true;
            }

            if (headerStr.contains(MICRO_VIDEO_MARKER)) {
                return true;
            }

            return false;
        } catch (Exception e) {
            return false;
        } finally {
            if (is != null) {
                try {
                    is.close();
                } catch (IOException e) {
                    // ignore
                }
            }
        }
    }

    private static boolean isJpeg(byte[] data) {
        if (data == null || data.length < 2) {
            return false;
        }
        return (data[0] & 0xFF) == 0xFF && (data[1] & 0xFF) == 0xD8;
    }

    private static byte[] readBytes(InputStream is, int maxBytes) throws IOException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        byte[] data = new byte[4096];
        int bytesRead;
        int totalRead = 0;

        while ((bytesRead = is.read(data, 0, Math.min(data.length, maxBytes - totalRead))) != -1) {
            buffer.write(data, 0, bytesRead);
            totalRead += bytesRead;
            if (totalRead >= maxBytes) {
                break;
            }
        }

        return buffer.toByteArray();
    }
}
