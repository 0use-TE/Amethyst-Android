package net.kdt.pojavlaunch;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.ListView;

import androidx.drawerlayout.widget.DrawerLayout;

import net.kdt.pojavlaunch.customcontrols.ControlData;
import net.kdt.pojavlaunch.customcontrols.ControlDrawerData;
import net.kdt.pojavlaunch.customcontrols.ControlJoystickData;
import net.kdt.pojavlaunch.customcontrols.ControlLayout;
import net.kdt.pojavlaunch.customcontrols.EditorExitable;
import net.kdt.pojavlaunch.prefs.LauncherPreferences;

import java.io.IOException;


public class CustomControlsActivity extends BaseActivity implements EditorExitable {
	private ControlLayout mControlLayout;

    public void action(int position) {
			switch(position) {
				case 0: mControlLayout.addControlButton(new ControlData("New")); break;
				case 1: mControlLayout.addDrawer(new ControlDrawerData()); break;
				case 2: mControlLayout.addJoystickButton(new ControlJoystickData()); break;
				case 3: mControlLayout.openLoadDialog(); break;
				case 4: mControlLayout.openSaveDialog(this); break;
				case 5: mControlLayout.openSetDefaultDialog(); break;
				case 6: // Saving the currently shown control
					try {
						Uri contentUri = DocumentsContract.buildDocumentUri(getString(R.string.storageProviderAuthorities), mControlLayout.saveToDirectory(mControlLayout.mLayoutFileName));

						Intent shareIntent = new Intent();
						shareIntent.setAction(Intent.ACTION_SEND);
						shareIntent.putExtra(Intent.EXTRA_STREAM, contentUri);
						shareIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
						shareIntent.setType("application/json");
						startActivity(shareIntent);

						Intent sendIntent = Intent.createChooser(shareIntent, mControlLayout.mLayoutFileName);
						startActivity(sendIntent);
					}catch (Exception e) {
						Tools.showError(this, e);
					}
					break;
			}
    }

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mControlLayout = new ControlLayout(this);
        setContentView(net.kdt.pojavlaunch.fragments.ControlUi.controls(this, mControlLayout));
		mControlLayout.setModifiable(true);
		try {
            String scope = getIntent().getStringExtra("touch_editor_scope");
            if (scope == null) {
                mControlLayout.loadLayout(LauncherPreferences.PREF_DEFAULTCTRL_PATH);
            } else {
                net.kdt.pojavlaunch.value.launcherprofiles.LauncherProfiles.load();
                net.kdt.pojavlaunch.value.launcherprofiles.MinecraftProfile profile =
                        net.kdt.pojavlaunch.value.launcherprofiles.LauncherProfiles.mainProfileJson.profiles.get(scope);
                net.kdt.pojavlaunch.fragments.TouchPresets.Settings preset =
                        net.kdt.pojavlaunch.fragments.TouchPresets.INSTANCE.resolved(this, scope, profile);
                if (net.kdt.pojavlaunch.fragments.TouchPresets.CUSTOM.equals(preset.getMode())) {
                    mControlLayout.loadLayout(profile != null && profile.controlFile != null
                            ? Tools.CTRLMAP_PATH + "/" + profile.controlFile : LauncherPreferences.PREF_DEFAULTCTRL_PATH);
                } else {
                    mControlLayout.loadLayout(net.kdt.pojavlaunch.fragments.TouchPresets.layout(this, preset));
                    mControlLayout.mLayoutFileName = preset.getMode();
                }
            }
		}catch (IOException e) {
			Tools.showError(this, e);
		}
	}

	@Override
	public void onBackPressed() {
		mControlLayout.askToExit(this);
	}

	@Override
	public void exitEditor() {
		super.onBackPressed();
	}
}
