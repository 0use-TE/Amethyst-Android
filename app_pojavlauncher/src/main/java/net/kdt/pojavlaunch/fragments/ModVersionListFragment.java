package net.kdt.pojavlaunch.fragments;

import android.content.Context;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ExpandableListAdapter;
import android.widget.ExpandableListView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import net.kdt.pojavlaunch.R;
import net.kdt.pojavlaunch.Tools;
import net.kdt.pojavlaunch.extra.ExtraCore;
import net.kdt.pojavlaunch.modloaders.ModloaderDownloadListener;
import net.kdt.pojavlaunch.modloaders.ModloaderListenerProxy;
import net.kdt.pojavlaunch.progresskeeper.ProgressKeeper;

import java.io.File;
import java.io.IOException;

public abstract class ModVersionListFragment<T> extends Fragment implements Runnable, ModloaderDownloadListener {
    private final String mExtraTag;
    private final InstallerUi ui = new InstallerUi();

    public ModVersionListFragment(String tag) { mExtraTag = tag + "_proxy"; }

    @Override public View onCreateView(@NonNull LayoutInflater inflater, @Nullable android.view.ViewGroup container, @Nullable Bundle state) {
        if (ui.getAdapter() == null) new Thread(this).start();
        return ui.versions(this);
    }

    @Override public void onStart() {
        super.onStart();
        ModloaderListenerProxy proxy = getTaskProxy();
        ui.setDownloading(proxy != null);
        if (proxy != null) proxy.attachListener(this);
    }

    @Override
    public void onStop() {
        ModloaderListenerProxy taskProxy = getTaskProxy();
        if(taskProxy != null) taskProxy.detachListener();
        super.onStop();
    }

    @Override
    public void run() {
        try {
            T versions = loadVersionList();
            Tools.runOnUiThread(() -> {
                if (!isAdded()) return;
                if (versions != null) ui.setAdapter(createAdapter(versions, getLayoutInflater()));
                else ui.setFailed(true);
            });
        } catch (Exception e) {
            Tools.runOnUiThread(() -> ui.setFailed(true));
        }
    }

    void install(Object forgeVersion) {
        if (ProgressKeeper.hasOngoingTasks() || ui.getDownloading()) {
            Toast.makeText(requireContext(), R.string.tasks_ongoing, Toast.LENGTH_LONG).show();
            return;
        }
        ModloaderListenerProxy taskProxy = new ModloaderListenerProxy();
        Runnable downloadTask = createDownloadTask(forgeVersion, taskProxy);
        setTaskProxyValue(taskProxy);
        taskProxy.attachListener(this);
        ui.setDownloading(true);
        new Thread(downloadTask).start();

    }

    @Override
    public void onDownloadFinished(File downloadedFile) {
        Tools.runOnUiThread(()->{
            Context context = requireContext();
            getTaskProxy().detachListener();
            deleteTaskProxy();
            ui.setDownloading(false);
            // Read the comment in FabricInstallFragment.onDownloadFinished() to see how this works
            getParentFragmentManager().popBackStackImmediate();
            onDownloadFinished(context, downloadedFile);
        });
    }

    @Override
    public void onDataNotAvailable() {
        Tools.runOnUiThread(()->{
            Context context = requireContext();
            getTaskProxy().detachListener();
            deleteTaskProxy();
            ui.setDownloading(false);
            Tools.dialog(context,
                    context.getString(R.string.global_error),
                    context.getString(getNoDataMsg()));
        });
    }

    @Override
    public void onDownloadError(Exception e) {
        Tools.runOnUiThread(()->{
            Context context = requireContext();
            getTaskProxy().detachListener();
            deleteTaskProxy();
            ui.setDownloading(false);
            Tools.showError(context, e);
        });
    }

    private void setTaskProxyValue(ModloaderListenerProxy proxy) {
        ExtraCore.setValue(mExtraTag, proxy);
    }
    private void deleteTaskProxy(){
        ExtraCore.removeValue(mExtraTag);
    }

    private ModloaderListenerProxy getTaskProxy() {
        return (ModloaderListenerProxy) ExtraCore.getValue(mExtraTag);
    }

    public abstract int getTitleText();
    public abstract int getNoDataMsg();

    public abstract T loadVersionList() throws IOException;

    public abstract ExpandableListAdapter createAdapter(T versionList, LayoutInflater layoutInflater);
    public abstract Runnable createDownloadTask(Object selectedVersion, ModloaderListenerProxy listenerProxy);
    public abstract void onDownloadFinished(Context context, File downloadedFile);
}
