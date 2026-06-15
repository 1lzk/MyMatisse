package com.zhihu.matisse.internal.ui.widget;

import android.content.ContentResolver;
import android.net.Uri;
import android.os.AsyncTask;

import com.zhihu.matisse.internal.utils.LivePhotoUtils;

import java.util.concurrent.ConcurrentHashMap;

public class LivePhotoDetector {

    private static final ConcurrentHashMap<Long, Boolean> sCache = new ConcurrentHashMap<>();

    public static void detect(ContentResolver resolver, long itemId, Uri uri, Callback callback) {
        Boolean cached = sCache.get(itemId);
        if (cached != null) {
            callback.onResult(cached);
            return;
        }

        new AsyncTask<Void, Void, Boolean>() {
            @Override
            protected Boolean doInBackground(Void... voids) {
                return LivePhotoUtils.isLivePhoto(resolver, uri);
            }

            @Override
            protected void onPostExecute(Boolean isLivePhoto) {
                sCache.put(itemId, isLivePhoto);
                callback.onResult(isLivePhoto);
            }
        }.execute();
    }

    public static void clearCache() {
        sCache.clear();
    }

    public interface Callback {
        void onResult(boolean isLivePhoto);
    }
}
