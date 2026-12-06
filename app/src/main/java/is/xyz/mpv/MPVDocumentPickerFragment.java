package is.xyz.mpv;

import android.net.Uri;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;

import is.xyz.filepicker.DocumentPickerFragment;

public class MPVDocumentPickerFragment extends DocumentPickerFragment {

    public MPVDocumentPickerFragment(@NonNull Uri root) {
        super(root);
    }

    @Override
    public void onClickCheckable(@NonNull View view, @NonNull FileViewHolder vh) {
        mListener.onDocumentPicked(vh.file, false);
    }

    @Override
    public boolean onLongClickCheckable(@NonNull View view, @NonNull DirViewHolder vh) {
        mListener.onDocumentPicked(vh.file, true);
        return true;
    }

    @Override
    public void onChangePath(Uri file) {
        AppCompatActivity activity = (AppCompatActivity) getActivity();
        if (activity instanceof FilePickerActivity)
            ((FilePickerActivity) activity).onPickerPathChanged();
    }

    public boolean isBackTop() {
        return mCurrentPath == null || mCurrentPath.equals(getRoot());
    }
}
