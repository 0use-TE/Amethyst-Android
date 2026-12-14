package net.kdt.pojavlaunch.fragments;

import android.graphics.Bitmap;
import android.os.Build;
import android.os.Bundle;
import android.util.Base64;
import android.util.Base64OutputStream;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.activity.result.ActivityResultLauncher;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import net.kdt.pojavlaunch.Tools;
import net.kdt.pojavlaunch.extra.ExtraConstants;
import net.kdt.pojavlaunch.extra.ExtraCore;
import net.kdt.pojavlaunch.prefs.LauncherPreferences;
import net.kdt.pojavlaunch.profiles.ProfileIconCache;
import net.kdt.pojavlaunch.profiles.VersionSelectorDialog;
import net.kdt.pojavlaunch.utils.CropperUtils;
import net.kdt.pojavlaunch.value.launcherprofiles.LauncherProfiles;
import net.kdt.pojavlaunch.value.launcherprofiles.MinecraftProfile;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

public class ProfileEditorFragment extends Fragment implements CropperUtils.CropperListener{
    public static final String TAG = "ProfileEditorFragment";
    public static final String DELETED_PROFILE = "deleted_profile";

    private String mProfileKey;
    private MinecraftProfile mTempProfile = null;
    private String mValueToConsume = "";
    private final ProfileUi editor = new ProfileUi();
    private final ActivityResultLauncher<?> mCropperLauncher = CropperUtils.registerCropper(this, this);


    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        if (mTempProfile == null) {
            mTempProfile = getProfile(LauncherPreferences.DEFAULT_PREF.getString(LauncherPreferences.PREF_KEY_CURRENT_PROFILE, ""));
            if ("vulkan_zink".equals(mTempProfile.pojavRendererName)) {
                mTempProfile.pojavRendererName = "opengles3_desktopgl_zink_kopper";
            }
        }
        String value = (String) ExtraCore.consumeValue(ExtraConstants.FILE_SELECTOR);
        if(value != null){
            if(mValueToConsume.equals(FileSelectorFragment.BUNDLE_SELECT_FOLDER)){
                mTempProfile.gameDir = value;
            }else{
                mTempProfile.controlFile = value;
            }
        }
        return editor.create(this, mTempProfile,
                ProfileIconCache.fetchIcon(getResources(), mProfileKey, mTempProfile.icon));
    }

    void saveProfile() {
        ProfileIconCache.dropIcon(mProfileKey);
        save();
        Tools.backToMainMenu(requireActivity());
    }

    void deleteProfile() {
        if(LauncherProfiles.mainProfileJson.profiles.size() > 1){
            ProfileIconCache.dropIcon(mProfileKey);
            LauncherProfiles.mainProfileJson.profiles.remove(mProfileKey);
            LauncherProfiles.write();
            ExtraCore.setValue(ExtraConstants.REFRESH_VERSION_SPINNER, DELETED_PROFILE);
        }

        Tools.removeCurrentFragment(requireActivity());
    }

    void chooseDirectory() {
        Bundle bundle = new Bundle(2);
        bundle.putBoolean(FileSelectorFragment.BUNDLE_SELECT_FOLDER, true);
        bundle.putString(FileSelectorFragment.BUNDLE_ROOT_PATH, Tools.DIR_GAME_HOME);
        bundle.putBoolean(FileSelectorFragment.BUNDLE_SHOW_FILE, false);
        mValueToConsume = FileSelectorFragment.BUNDLE_SELECT_FOLDER;

        Tools.swapFragment(requireActivity(),
                FileSelectorFragment.class, FileSelectorFragment.TAG, bundle);
    }

    void chooseControls() {
        Bundle bundle = new Bundle(3);
        bundle.putBoolean(FileSelectorFragment.BUNDLE_SELECT_FOLDER, false);
        bundle.putString(FileSelectorFragment.BUNDLE_ROOT_PATH, Tools.CTRLMAP_PATH);
        mValueToConsume = FileSelectorFragment.BUNDLE_SELECT_FILE;

        Tools.swapFragment(requireActivity(),
                FileSelectorFragment.class, FileSelectorFragment.TAG, bundle);
    }

    void chooseVersion() {
        VersionSelectorDialog.open(requireContext(), false, (id, snapshot) -> {
            mTempProfile.lastVersionId = id;
            editor.setVersion(id);
        });
    }

    void chooseIcon() {
        CropperUtils.startCropper(mCropperLauncher);
    }

    private MinecraftProfile getProfile(@NonNull String profile){
        MinecraftProfile minecraftProfile;
        if(getArguments() == null) {
            // EDGE CASE: User leaves Pojav in background. Pojav gets terminated in the background.
            // Current selected fragment and its arguments are saved.
            // User returns to Pojav. Android restarts process and reinitializes fragment without
            // going to the main screen. mainProfileJson and profiles left uninitialized, which
            // results in a crash.
            // Reload the profiles to avoid this edge case.
            LauncherProfiles.load();
            MinecraftProfile originalProfile = LauncherProfiles.mainProfileJson.profiles.get(profile);
            // EDGE CASE: User edits the JSON, so the profile that was edited no longer exists.
            // Create a brand new profile as a fallback for this case.
            if(originalProfile != null) minecraftProfile = new MinecraftProfile(originalProfile);
            else minecraftProfile = MinecraftProfile.createTemplate();
            mProfileKey = profile;
        }else{
            minecraftProfile = MinecraftProfile.createTemplate();
            mProfileKey = LauncherProfiles.getFreeProfileKey();
            minecraftProfile.gameDir = LauncherProfiles.instanceDirectory(mProfileKey);
        }
        return minecraftProfile;
    }


    private void save(){
        if (mTempProfile.javaArgs != null) {
            mTempProfile.javaArgs = mTempProfile.javaArgs.replaceAll("[\r\n]+", " ").trim();
            if (mTempProfile.javaArgs.isEmpty()) mTempProfile.javaArgs = null;
        }
        if ("".equals(mTempProfile.gameDir)) mTempProfile.gameDir = null;
        if ("".equals(mTempProfile.controlFile)) mTempProfile.controlFile = null;

        LauncherProfiles.mainProfileJson.profiles.put(mProfileKey, mTempProfile);
        LauncherProfiles.write();
        ExtraCore.setValue(ExtraConstants.REFRESH_VERSION_SPINNER, mProfileKey);
    }

    @Override
    public void onCropped(Bitmap contentBitmap) {
        editor.setCropped(contentBitmap);
        Log.i("bitmap", "w="+contentBitmap.getWidth() +" h="+contentBitmap.getHeight());
        ByteArrayOutputStream byteArrayOutputStream = new ByteArrayOutputStream();
        try (Base64OutputStream base64OutputStream = new Base64OutputStream(byteArrayOutputStream, Base64.NO_WRAP)) {
            contentBitmap.compress(
                Build.VERSION.SDK_INT < Build.VERSION_CODES.R ?
                    // On Android < 30, there was no distinction between "lossy" and "lossless",
                    // and the type is picked by the quality parameter. We set the quality to 60.
                    // so it should be lossy,
                    Bitmap.CompressFormat.WEBP:
                    // On Android >= 30, we can explicitly specify that we want lossy compression
                    // with the visual quality of 60.
                    Bitmap.CompressFormat.WEBP_LOSSY,
                60,
                base64OutputStream
            );
            base64OutputStream.flush();
            byteArrayOutputStream.flush();
        }catch (IOException e) {
            Tools.showErrorRemote(e);
            return;
        }
        String iconLine = new String(byteArrayOutputStream.toByteArray(), StandardCharsets.UTF_8);
        mTempProfile.icon = "data:image/webp;base64," + iconLine;
    }

    @Override
    public void onFailed(Exception exception) {
        Tools.showErrorRemote(exception);
    }
}
