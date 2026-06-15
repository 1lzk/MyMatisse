package com.zhihu.matisse.internal.utils;

import android.content.ContentResolver;
import android.net.Uri;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

public final class LivePhotoVideoExtractor {

    private static final String TAG = "LivePhotoExtractor";

    private LivePhotoVideoExtractor() {
    }

    public static File extractVideo(ContentResolver resolver, Uri uri, File cacheDir) {
        try {
            File tempFile = new File(cacheDir, "temp_live_" + System.currentTimeMillis());
            if (!copyToFile(resolver, uri, tempFile)) {
                tempFile.delete();
                return null;
            }
            Log.d(TAG, "temp file size: " + tempFile.length());

            int videoOffset = findVideoOffset(tempFile);
            Log.d(TAG, "video offset: " + videoOffset);
            if (videoOffset < 0) {
                tempFile.delete();
                return null;
            }

            File videoFile = new File(cacheDir, "live_photo_" + System.currentTimeMillis() + ".mp4");
            if (splitFile(tempFile, videoOffset, videoFile)) {
                tempFile.delete();
                Log.d(TAG, "video file size: " + videoFile.length());
                logFirstBytes(videoFile, "video file");
                return videoFile;
            }

            tempFile.delete();
            return null;
        } catch (Exception e) {
            Log.e(TAG, "extractVideo error", e);
            return null;
        }
    }

    private static void logFirstBytes(File file, String label) {
        RandomAccessFile raf = null;
        try {
            raf = new RandomAccessFile(file, "r");
            byte[] header = new byte[Math.min(32, (int) raf.length())];
            raf.readFully(header);
            StringBuilder sb = new StringBuilder();
            for (byte b : header) {
                sb.append(String.format("%02X ", b & 0xFF));
            }
            Log.d(TAG, label + " first bytes: " + sb.toString());
        } catch (Exception e) {
            Log.e(TAG, "logFirstBytes error", e);
        } finally {
            closeQuietly(raf);
        }
    }

    private static int findVideoOffset(File file) {
        RandomAccessFile raf = null;
        try {
            raf = new RandomAccessFile(file, "r");
            int fileSize = (int) Math.min(raf.length(), 16 * 1024 * 1024);
            byte[] data = new byte[fileSize];
            raf.readFully(data);

            int offset = findMp4FtypOffset(data);
            if (offset >= 0) {
                Log.d(TAG, "found via ftyp at offset: " + offset);
                return offset;
            }

            offset = findVideoAfterJpegEnd(data);
            if (offset >= 0) {
                Log.d(TAG, "found via jpeg end at offset: " + offset);
                return offset;
            }

            offset = findMp4PatternOffset(data);
            if (offset >= 0) {
                Log.d(TAG, "found via mdat/moov pattern at offset: " + offset);
                return offset;
            }

            Log.d(TAG, "no video offset found");
            return -1;
        } catch (Exception e) {
            Log.e(TAG, "findVideoOffset error", e);
            return -1;
        } finally {
            closeQuietly(raf);
        }
    }

    private static int findMp4FtypOffset(byte[] data) {
        for (int i = 0; i < data.length - 8; i++) {
            if (isFtypBox(data, i)) {
                return i;
            }
        }
        return -1;
    }

    private static boolean isFtypBox(byte[] data, int offset) {
        if (offset + 8 > data.length) return false;

        int size = ByteBuffer.wrap(data, offset, 4).order(ByteOrder.BIG_ENDIAN).getInt();
        if (size < 8 || size > 1024) return false;

        return data[offset + 4] == 'f'
                && data[offset + 5] == 't'
                && data[offset + 6] == 'y'
                && data[offset + 7] == 'p';
    }

    private static int findVideoAfterJpegEnd(byte[] data) {
        for (int i = 0; i < data.length - 8; i++) {
            if ((data[i] & 0xFF) == 0xFF && (data[i + 1] & 0xFF) == 0xD9) {
                int afterJpeg = i + 2;
                while (afterJpeg < data.length && data[afterJpeg] == 0x00) {
                    afterJpeg++;
                }
                if (afterJpeg + 8 <= data.length && isFtypBox(data, afterJpeg)) {
                    return afterJpeg;
                }
                if (afterJpeg + 4 <= data.length) {
                    byte b0 = data[afterJpeg];
                    byte b1 = data[afterJpeg + 1];
                    byte b2 = data[afterJpeg + 2];
                    byte b3 = data[afterJpeg + 3];
                    if ((b0 & 0xFF) == 0x00 && (b1 & 0xFF) == 0x00
                            && (b2 & 0xFF) == 0x00
                            && ((b3 & 0xFF) == 0x18 || (b3 & 0xFF) == 0x1C
                            || (b3 & 0xFF) == 0x14 || (b3 & 0xFF) == 0x20)) {
                        return afterJpeg;
                    }
                }
            }
        }
        return -1;
    }

    private static int findMp4PatternOffset(byte[] data) {
        byte[] mdat = {'m', 'd', 'a', 't'};
        byte[] moov = {'m', 'o', 'o', 'v'};

        for (int i = 4; i < data.length - 8; i++) {
            if (matchBytes(data, i + 4, mdat) || matchBytes(data, i + 4, moov)) {
                int size = ByteBuffer.wrap(data, i, 4).order(ByteOrder.BIG_ENDIAN).getInt();
                if (size > 0 && size < 100 * 1024 * 1024) {
                    return i;
                }
            }
        }
        return -1;
    }

    private static boolean matchBytes(byte[] data, int offset, byte[] pattern) {
        if (offset + pattern.length > data.length) return false;
        for (int i = 0; i < pattern.length; i++) {
            if (data[offset + i] != pattern[i]) return false;
        }
        return true;
    }

    private static boolean copyToFile(ContentResolver resolver, Uri uri, File dest) {
        InputStream is = null;
        FileOutputStream fos = null;
        try {
            is = resolver.openInputStream(uri);
            if (is == null) return false;
            fos = new FileOutputStream(dest);
            byte[] buffer = new byte[8192];
            int bytesRead;
            while ((bytesRead = is.read(buffer)) != -1) {
                fos.write(buffer, 0, bytesRead);
            }
            fos.flush();
            return true;
        } catch (Exception e) {
            return false;
        } finally {
            closeQuietly(is);
            closeQuietly(fos);
        }
    }

    private static boolean splitFile(File src, int offset, File dest) {
        InputStream is = null;
        FileOutputStream fos = null;
        try {
            is = new java.io.FileInputStream(src);
            long skipped = is.skip(offset);
            if (skipped != offset) {
                Log.e(TAG, "skip failed: expected " + offset + ", skipped " + skipped);
                return false;
            }
            fos = new FileOutputStream(dest);
            byte[] buffer = new byte[8192];
            int bytesRead;
            while ((bytesRead = is.read(buffer)) != -1) {
                fos.write(buffer, 0, bytesRead);
            }
            fos.flush();
            boolean ok = dest.length() > 0;
            Log.d(TAG, "splitFile result: " + ok + ", dest size: " + dest.length());
            return ok;
        } catch (Exception e) {
            Log.e(TAG, "splitFile error", e);
            return false;
        } finally {
            closeQuietly(is);
            closeQuietly(fos);
        }
    }

    private static void closeQuietly(java.io.Closeable closeable) {
        if (closeable != null) {
            try {
                closeable.close();
            } catch (IOException ignored) {
            }
        }
    }
}
