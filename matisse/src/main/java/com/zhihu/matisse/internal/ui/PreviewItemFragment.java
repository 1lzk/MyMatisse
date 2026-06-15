/*
 * Copyright 2017 Zhihu Inc.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.zhihu.matisse.internal.ui;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.graphics.Matrix;
import android.graphics.SurfaceTexture;
import android.graphics.Point;
import android.graphics.drawable.Drawable;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.AsyncTask;
import android.os.Bundle;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import android.view.Surface;
import android.view.TextureView;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.Toast;

import com.zhihu.matisse.R;
import com.zhihu.matisse.internal.entity.Item;
import com.zhihu.matisse.internal.entity.SelectionSpec;
import com.zhihu.matisse.internal.ui.widget.LivePhotoDetector;
import com.zhihu.matisse.internal.ui.widget.MediaGrid;
import com.zhihu.matisse.internal.utils.LivePhotoVideoExtractor;
import com.zhihu.matisse.internal.utils.PhotoMetadataUtils;
import com.zhihu.matisse.listener.OnFragmentInteractionListener;

import java.io.File;
import java.io.IOException;

import it.sephiroth.android.library.imagezoom.ImageViewTouch;
import it.sephiroth.android.library.imagezoom.ImageViewTouchBase;

public class PreviewItemFragment extends Fragment {

    private static final String ARGS_ITEM = "args_item";
    private OnFragmentInteractionListener mListener;
    private MediaPlayer mLivePhotoPlayer;
    private File mPendingLivePhotoVideo;

    public static PreviewItemFragment newInstance(Item item) {
        PreviewItemFragment fragment = new PreviewItemFragment();
        Bundle bundle = new Bundle();
        bundle.putParcelable(ARGS_ITEM, item);
        fragment.setArguments(bundle);
        return fragment;
    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_preview_item, container, false);
    }

    @Override
    public void onViewCreated(View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        final Item item = getArguments().getParcelable(ARGS_ITEM);
        if (item == null) {
            return;
        }

        View videoPlayButton = view.findViewById(R.id.video_play_button);
        final TextureView videoView = view.findViewById(R.id.live_photo_video_view);

        if (item.isVideo()) {
            videoPlayButton.setVisibility(View.VISIBLE);
            videoPlayButton.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Intent intent = new Intent(Intent.ACTION_VIEW);
                    intent.setDataAndType(item.uri, "video/*");
                    try {
                        startActivity(intent);
                    } catch (ActivityNotFoundException e) {
                        Toast.makeText(getContext(), R.string.error_no_video_activity, Toast.LENGTH_SHORT).show();
                    }
                }
            });
        } else {
            videoPlayButton.setVisibility(View.GONE);
        }

        final ImageViewTouch image = (ImageViewTouch) view.findViewById(R.id.image_view);
        image.setDisplayType(ImageViewTouchBase.DisplayType.FIT_TO_SCREEN);

        image.setSingleTapListener(new ImageViewTouch.OnImageViewTouchSingleTapListener() {
            @Override
            public void onSingleTapConfirmed() {
                if (mListener != null) {
                    mListener.onClick();
                }
            }
        });

        Point size = PhotoMetadataUtils.getBitmapSize(item.getContentUri(), getActivity());
        if (item.isGif()) {
            SelectionSpec.getInstance().imageEngine.loadGifImage(getContext(), size.x, size.y, image,
                    item.getContentUri());
        } else {
            SelectionSpec.getInstance().imageEngine.loadImage(getContext(), size.x, size.y, image,
                    item.getContentUri());
        }

        if (!item.isVideo() && !item.isGif() && SelectionSpec.getInstance().livePhotoEnabled) {
            LivePhotoDetector.detect(getContext().getContentResolver(), item.id, item.getContentUri(),
                    new LivePhotoDetector.Callback() {
                        @Override
                        public void onResult(boolean isLivePhoto) {
                            if (!isAdded()) return;
                            if (isLivePhoto) {
                                setupLivePhotoSelect(view, image, item);
                            }
                        }
                    });
        }
    }

    private boolean mLivePhotoSelectPositioned = false;


    private void positionLivePhotoSelect(View button, ImageViewTouch image) {
        attemptPosition(button, image, 0);
    }

    private void attemptPosition(View button, ImageViewTouch image, int attempt) {
//        android.util.Log.d("LivePhoto", "attemptPosition attempt=" + attempt);
        if (attempt > 20) {
//            android.util.Log.d("LivePhoto", "attemptPosition gave up after 20 attempts");
            return;
        }
        button.postDelayed(new Runnable() {
            @Override
            public void run() {
                Drawable drawable = image.getDrawable();
                int btnH = button.getHeight();
//                android.util.Log.d("LivePhoto", "check: drawable=" + (drawable != null) + " btnH=" + btnH + " attempt=" + attempt);
                if (drawable != null && btnH > 0) {
                    doPositionLivePhotoSelect(button, image);
                } else {
                    attemptPosition(button, image, attempt + 1);
                }
            }
        }, 100);
    }

    private void doPositionLivePhotoSelect(View button, ImageViewTouch image) {
        Drawable drawable = image.getDrawable();
        if (drawable == null) {
            button.setVisibility(View.GONE);
            return;
        }

        float density = getResources().getDisplayMetrics().density;
        int padding = (int) (16 * density);

        int viewW = image.getWidth();
        int viewH = image.getHeight();
        int imgW = drawable.getIntrinsicWidth();
        int imgH = drawable.getIntrinsicHeight();

        float scale = Math.min((float) viewW / imgW, (float) viewH / imgH);
        float displayedW = imgW * scale;
        float displayedH = imgH * scale;
        float offsetX = (viewW - displayedW) / 2f;
        float offsetY = (viewH - displayedH) / 2f;

        float x = offsetX + padding;
        float y = offsetY + displayedH - button.getHeight() - padding;

        button.setX(x);
        button.setY(y);
        button.setVisibility(View.VISIBLE);
    }

    private boolean mLivePhotoPlayed = false;

    private void setupLivePhotoSelect(View root, ImageViewTouch image, Item item) {
        View livePhotoSelect = root.findViewById(R.id.live_photo_select);
        ImageView livePhotoIcon = root.findViewById(R.id.live_photo_icon);

        boolean[] included = {true};
        if (mListener instanceof BasePreviewActivity) {
            included[0] = !MediaGrid.isLivePhotoClosed(item.id);
        }
        livePhotoIcon.setImageResource(
                included[0] ? R.drawable.ic_live_photo_checked : R.drawable.ic_live_photo_unchecked);

        if (included[0] && mListener instanceof BasePreviewActivity) {
            mListener.onLivePhotoIncludedChanged(item.id, true);
        }

        livePhotoSelect.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                included[0] = !included[0];
                livePhotoIcon.setImageResource(
                        included[0] ? R.drawable.ic_live_photo_checked : R.drawable.ic_live_photo_unchecked);
                if (mListener != null) {
                    mListener.onLivePhotoIncludedChanged(item.id, included[0]);
                }
                if (included[0] && !mLivePhotoPlayed) {
                    playLivePhotoOnce(image, item);
                }
            }
        });

        livePhotoSelect.setVisibility(View.INVISIBLE);
        positionLivePhotoSelect(livePhotoSelect, image);
        mLivePhotoSelectPositioned = true;

        if (included[0]) {
            playLivePhotoOnce(image, item);
        }
    }

    private void playLivePhotoOnce(ImageViewTouch image, Item item) {
        if (mLivePhotoPlayed) return;
        mLivePhotoPlayed = true;

        Context context = getContext();
        if (context == null) return;

        File cacheDir = new File(context.getCacheDir(), "live_photo_cache");
        if (!cacheDir.exists()) cacheDir.mkdirs();

        final TextureView videoView = getView().findViewById(R.id.live_photo_video_view);

        videoView.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
            @Override
            public void onSurfaceTextureAvailable(SurfaceTexture surface, int width, int height) {
                if (mPendingLivePhotoVideo != null) {
                    prepareAutoPlay(videoView, mPendingLivePhotoVideo);
                    mPendingLivePhotoVideo = null;
                }
            }
            @Override
            public void onSurfaceTextureSizeChanged(SurfaceTexture s, int w, int h) {}
            @Override
            public boolean onSurfaceTextureDestroyed(SurfaceTexture surface) {
                stopLivePhotoPlayback(null, videoView);
                return true;
            }
            @Override
            public void onSurfaceTextureUpdated(SurfaceTexture surface) {}
        });

        new AsyncTask<Void, Void, File>() {
            @Override
            protected File doInBackground(Void... voids) {
                return LivePhotoVideoExtractor.extractVideo(
                        context.getContentResolver(), item.getContentUri(), cacheDir);
            }
            @Override
            protected void onPostExecute(File videoFile) {
                if (!isAdded()) return;
                if (videoFile != null && videoFile.exists()) {
                    videoView.setAlpha(0f);
                    videoView.setVisibility(View.VISIBLE);
                    if (videoView.isAvailable()) {
                        prepareAutoPlay(videoView, videoFile);
                    } else {
                        mPendingLivePhotoVideo = videoFile;
                    }
                }
            }
        }.execute();
    }

    private void prepareAutoPlay(TextureView videoView, File videoFile) {
        Context context = getContext();
        if (context == null) return;
        stopLivePhotoPlayer();
        mLivePhotoPlayer = new MediaPlayer();
        Surface surface = new Surface(videoView.getSurfaceTexture());
        try {
            mLivePhotoPlayer.setSurface(surface);
            mLivePhotoPlayer.setDataSource(context, Uri.fromFile(videoFile));
            mLivePhotoPlayer.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                @Override
                public void onPrepared(MediaPlayer mp) {
                    updateLivePhotoVideoTransform(videoView, mp.getVideoWidth(), mp.getVideoHeight());
                    mp.seekTo(0);
                    mp.start();
                }
            });
            mLivePhotoPlayer.setOnInfoListener(new MediaPlayer.OnInfoListener() {
                @Override
                public boolean onInfo(MediaPlayer mp, int what, int extra) {
                    if (what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) {
                        videoView.setAlpha(1f);
                    }
                    return false;
                }
            });
            mLivePhotoPlayer.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                @Override
                public void onCompletion(MediaPlayer mp) {
                    stopLivePhotoPlayback(null, videoView);
                }
            });
            mLivePhotoPlayer.prepareAsync();
        } catch (IOException | IllegalStateException e) {
            stopLivePhotoPlayback(null, videoView);
        } finally {
            surface.release();
        }
    }

    private void updateLivePhotoVideoTransform(TextureView videoView, int videoWidth, int videoHeight) {
        int viewWidth = videoView.getWidth();
        int viewHeight = videoView.getHeight();
        if (viewWidth == 0 || viewHeight == 0 || videoWidth == 0 || videoHeight == 0) {
            videoView.setTransform(null);
            return;
        }

        float viewRatio = (float) viewWidth / viewHeight;
        float videoRatio = (float) videoWidth / videoHeight;
        float scaleX = 1f;
        float scaleY = 1f;
        if (videoRatio > viewRatio) {
            scaleY = viewRatio / videoRatio;
        } else {
            scaleX = videoRatio / viewRatio;
        }

        Matrix matrix = new Matrix();
        matrix.setScale(scaleX, scaleY, viewWidth / 2f, viewHeight / 2f);
        videoView.setTransform(matrix);
    }

    private void stopLivePhotoPlayback(ImageViewTouch image, TextureView videoView) {
        mPendingLivePhotoVideo = null;
        stopLivePhotoPlayer();
        videoView.setAlpha(1f);
        videoView.setTransform(null);
        videoView.setVisibility(View.GONE);
    }

    private void stopLivePhotoPlayer() {
        if (mLivePhotoPlayer != null) {
            mLivePhotoPlayer.setOnPreparedListener(null);
            mLivePhotoPlayer.setOnInfoListener(null);
            mLivePhotoPlayer.setOnCompletionListener(null);
            mLivePhotoPlayer.release();
            mLivePhotoPlayer = null;
        }
    }

    public void resetView() {
        mLivePhotoSelectPositioned = false;
        mLivePhotoPlayed = false;
        if (getView() != null) {
            View livePhotoSelect = getView().findViewById(R.id.live_photo_select);
            if (livePhotoSelect != null) {
                livePhotoSelect.setVisibility(View.GONE);
            }
            ((ImageViewTouch) getView().findViewById(R.id.image_view)).resetMatrix();
            TextureView videoView = getView().findViewById(R.id.live_photo_video_view);
            if (videoView.getVisibility() == View.VISIBLE) {
                stopLivePhotoPlayback(null, videoView);
            }
        }
    }

    public void refreshLivePhotoSelect() {
        if (getView() == null) return;
        if (!SelectionSpec.getInstance().livePhotoEnabled) return;
        mLivePhotoSelectPositioned = false;
        mLivePhotoPlayed = false;
        final Item item = getArguments().getParcelable(ARGS_ITEM);
        if (item == null || item.isVideo() || item.isGif()) return;

        final ImageViewTouch image = getView().findViewById(R.id.image_view);
        LivePhotoDetector.detect(getContext().getContentResolver(), item.id, item.getContentUri(),
                new LivePhotoDetector.Callback() {
                    @Override
                    public void onResult(boolean isLivePhoto) {
                        if (!isAdded()) return;
                        if (isLivePhoto) {
                            setupLivePhotoSelect(getView(), image, item);
                        } else {
                            View livePhotoSelect = getView().findViewById(R.id.live_photo_select);
                            if (livePhotoSelect != null) livePhotoSelect.setVisibility(View.GONE);
                        }
                    }
                });
    }

    @Override
    public void onDestroyView() {
        stopLivePhotoPlayer();
        super.onDestroyView();
    }


    @Override
    public void onAttach(Context context) {
        super.onAttach(context);
        if (context instanceof OnFragmentInteractionListener) {
            mListener = (OnFragmentInteractionListener) context;
        } else {
            throw new RuntimeException(context.toString()
                    + " must implement OnFragmentInteractionListener");
        }
    }

    @Override
    public void onDetach() {
        super.onDetach();
        mListener = null;
    }
}
