package net.kdt.pojavlaunch.customcontrols.gamepad;

import android.content.Context;
import android.graphics.Color;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.CompoundButton;
import android.widget.ImageView;
import android.widget.Spinner;

import androidx.annotation.NonNull;
import androidx.appcompat.widget.SwitchCompat;
import androidx.recyclerview.widget.RecyclerView;

import net.kdt.pojavlaunch.EfficientAndroidLWJGLKeycode;
import net.kdt.pojavlaunch.GrabListener;
import net.kdt.pojavlaunch.R;
import net.kdt.pojavlaunch.Tools;

import android.widget.TextView;

public class GamepadMapperAdapter extends RecyclerView.Adapter<GamepadMapperAdapter.ViewHolder> implements GamepadDataProvider {
    private static final int BUTTON_COUNT = 20;

    private GamepadMap mSimulatedGamepadMap;
    private RebinderButton[] mRebinderButtons;
    private GamepadEmulatedButton[] mRealButtons;
    private final ArrayAdapter<String> mKeyAdapter;
    private final int mSpecialKeycodeCount;
    private GrabListener mGamepadGrabListener;
    private boolean mGrabState = false;
    private boolean mOldState = false;

    public GamepadMapperAdapter(Context context) {
        GamepadMapStore.load();
        mKeyAdapter = new ArrayAdapter<>(context, R.layout.item_centered_textview_large);
        String[] specialKeycodeNames = GamepadMap.getSpecialKeycodeNames();
        mSpecialKeycodeCount = specialKeycodeNames.length;
        mKeyAdapter.addAll(specialKeycodeNames);
        mKeyAdapter.addAll(EfficientAndroidLWJGLKeycode.generateKeyName());
        createRebinderMap();
        updateRealButtons();
    }

    private void createRebinderMap() {
        mRebinderButtons = new RebinderButton[BUTTON_COUNT];
        mRealButtons = new GamepadEmulatedButton[BUTTON_COUNT];
        mSimulatedGamepadMap = new GamepadMap();
        int index = 0;
        mSimulatedGamepadMap.BUTTON_A = mRebinderButtons[index++] = new RebinderButton(R.drawable.button_a, R.string.controller_button_a);
        mSimulatedGamepadMap.BUTTON_B = mRebinderButtons[index++] = new RebinderButton(R.drawable.button_b, R.string.controller_button_b);
        mSimulatedGamepadMap.BUTTON_X = mRebinderButtons[index++] = new RebinderButton(R.drawable.button_x, R.string.controller_button_x);
        mSimulatedGamepadMap.BUTTON_Y = mRebinderButtons[index++] = new RebinderButton(R.drawable.button_y, R.string.controller_button_y);
        mSimulatedGamepadMap.BUTTON_START = mRebinderButtons[index++] = new RebinderButton(R.drawable.button_start, R.string.controller_button_start);
        mSimulatedGamepadMap.BUTTON_SELECT = mRebinderButtons[index++] = new RebinderButton(R.drawable.button_select, R.string.controller_button_select);
        mSimulatedGamepadMap.TRIGGER_RIGHT = mRebinderButtons[index++] = new RebinderButton(R.drawable.trigger_right, R.string.controller_button_trigger_right);
        mSimulatedGamepadMap.TRIGGER_LEFT = mRebinderButtons[index++] = new RebinderButton(R.drawable.trigger_left, R.string.controller_button_trigger_left);
        mSimulatedGamepadMap.SHOULDER_RIGHT = mRebinderButtons[index++] = new RebinderButton(R.drawable.shoulder_right, R.string.controller_button_shoulder_right);
        mSimulatedGamepadMap.SHOULDER_LEFT = mRebinderButtons[index++] = new RebinderButton(R.drawable.shoulder_left, R.string.controller_button_shoulder_left);
        mSimulatedGamepadMap.DIRECTION_FORWARD = mRebinderButtons[index++] = new RebinderButton(R.drawable.stick_right, R.string.controller_direction_forward);
        mSimulatedGamepadMap.DIRECTION_RIGHT = mRebinderButtons[index++] = new RebinderButton(R.drawable.stick_right, R.string.controller_direction_right);
        mSimulatedGamepadMap.DIRECTION_LEFT = mRebinderButtons[index++] = new RebinderButton(R.drawable.stick_right, R.string.controller_direction_left);
        mSimulatedGamepadMap.DIRECTION_BACKWARD = mRebinderButtons[index++] = new RebinderButton(R.drawable.stick_right, R.string.controller_direction_backward);
        mSimulatedGamepadMap.THUMBSTICK_RIGHT = mRebinderButtons[index++] = new RebinderButton(R.drawable.stick_right_click, R.string.controller_stick_press_r);
        mSimulatedGamepadMap.THUMBSTICK_LEFT = mRebinderButtons[index++] = new RebinderButton(R.drawable.stick_left_click, R.string.controller_stick_press_l);
        mSimulatedGamepadMap.DPAD_UP = mRebinderButtons[index++] = new RebinderButton(R.drawable.dpad_up, R.string.controller_dpad_up);
        mSimulatedGamepadMap.DPAD_DOWN = mRebinderButtons[index++] = new RebinderButton(R.drawable.dpad_down, R.string.controller_dpad_down);
        mSimulatedGamepadMap.DPAD_RIGHT = mRebinderButtons[index++] = new RebinderButton(R.drawable.dpad_right, R.string.controller_dpad_right);
        mSimulatedGamepadMap.DPAD_LEFT = mRebinderButtons[index] = new RebinderButton(R.drawable.dpad_left, R.string.controller_dpad_left);
    }

    private void updateRealButtons() {
        GamepadMap currentRealMap = mGrabState ? GamepadMapStore.getGameMap() : GamepadMapStore.getMenuMap();
        int index = 0;
        mRealButtons[index++] = currentRealMap.BUTTON_A;
        mRealButtons[index++] = currentRealMap.BUTTON_B;
        mRealButtons[index++] = currentRealMap.BUTTON_X;
        mRealButtons[index++] = currentRealMap.BUTTON_Y;
        mRealButtons[index++] = currentRealMap.BUTTON_START;
        mRealButtons[index++] = currentRealMap.BUTTON_SELECT;
        mRealButtons[index++] = currentRealMap.TRIGGER_RIGHT;
        mRealButtons[index++] = currentRealMap.TRIGGER_LEFT;
        mRealButtons[index++] = currentRealMap.SHOULDER_RIGHT;
        mRealButtons[index++] = currentRealMap.SHOULDER_LEFT;
        mRealButtons[index++] = currentRealMap.DIRECTION_FORWARD;
        mRealButtons[index++] = currentRealMap.DIRECTION_RIGHT;
        mRealButtons[index++] = currentRealMap.DIRECTION_LEFT;
        mRealButtons[index++] = currentRealMap.DIRECTION_BACKWARD;
        mRealButtons[index++] = currentRealMap.THUMBSTICK_RIGHT;
        mRealButtons[index++] = currentRealMap.THUMBSTICK_LEFT;
        mRealButtons[index++] = currentRealMap.DPAD_UP;
        mRealButtons[index++] = currentRealMap.DPAD_DOWN;
        mRealButtons[index++] = currentRealMap.DPAD_RIGHT;
        mRealButtons[index] = currentRealMap.DPAD_LEFT;
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        androidx.compose.ui.platform.ComposeView view = new androidx.compose.ui.platform.ComposeView(parent.getContext());
        view.setLayoutParams(new RecyclerView.LayoutParams(-1,-2));
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        holder.attach(position);
    }

    @Override
    public void onViewRecycled(@NonNull ViewHolder holder) {
        super.onViewRecycled(holder);
        holder.detach();
    }

    @Override
    public int getItemCount() {
        return mRebinderButtons.length;
    }

    private void updateStickIcons() {
        // Which stick is used for keyboard emulation depends on grab state, so we need
        // to update the mapper UI icons accordingly
        int stickIcon = mGrabState ? R.drawable.stick_left : R.drawable.stick_right;
        ((RebinderButton)mSimulatedGamepadMap.DIRECTION_FORWARD).iconResourceId = stickIcon;
        ((RebinderButton)mSimulatedGamepadMap.DIRECTION_BACKWARD).iconResourceId = stickIcon;
        ((RebinderButton)mSimulatedGamepadMap.DIRECTION_RIGHT).iconResourceId = stickIcon;
        ((RebinderButton)mSimulatedGamepadMap.DIRECTION_LEFT).iconResourceId = stickIcon;
    }

    private static class RebinderButton extends GamepadButton {
        public int iconResourceId;
        public final int localeResourceId;
        private GamepadMapperAdapter.ViewHolder mButtonHolder;

        public RebinderButton(int iconResourceId, int localeResourceId) {
            this.iconResourceId = iconResourceId;
            this.localeResourceId = localeResourceId;
        }

        public void changeViewHolder(GamepadMapperAdapter.ViewHolder viewHolder) {
            mButtonHolder = viewHolder;
            if(mButtonHolder != null) mButtonHolder.setPressed(mIsDown);
        }
        
        @Override
        protected void onDownStateChanged(boolean isDown) {
            if(mButtonHolder == null) return;
            mButtonHolder.setPressed(isDown);
        }
    }
    
    public class ViewHolder extends RecyclerView.ViewHolder {
        private final net.kdt.pojavlaunch.fragments.PadRow row;
        private int position = -1;
        ViewHolder(androidx.compose.ui.platform.ComposeView view) {
            super(view);
            row = new net.kdt.pojavlaunch.fragments.PadRow(view);
        }

        private void attach(int index) {
            if (position >= 0) detach();
            position = index;
            RebinderButton source = mRebinderButtons[index];
            GamepadEmulatedButton button = mRealButtons[index];
            row.bind(source.iconResourceId, source.localeResourceId, button, mKeyAdapter, mSpecialKeycodeCount);
            source.changeViewHolder(this);
        }

        private void detach() {
            if (position >= 0 && mRebinderButtons[position].mButtonHolder == this)
                mRebinderButtons[position].changeViewHolder(null);
            position = -1;
        }

        private void setPressed(boolean value) { row.setPressed(value); }
    }

    @Override
    public GamepadMap getMenuMap() {
        return mSimulatedGamepadMap;
    }

    @Override
    public GamepadMap getGameMap() {
        return mSimulatedGamepadMap;
    }

    @Override
    public boolean isGrabbing() {
        return mGrabState;
    }

    @Override
    public void attachGrabListener(GrabListener grabListener) {
        mGamepadGrabListener = grabListener;
        grabListener.onGrabState(mGrabState);
    }

    @Override
    public void detachGrabListener(GrabListener grabListener) {
        mGamepadGrabListener = null;
    }

    public void setGrabState(boolean newState) {
        mGrabState = newState;
        if(mGamepadGrabListener != null) mGamepadGrabListener.onGrabState(newState);
        if(mGrabState == mOldState) return;
        updateRealButtons();
        updateStickIcons();
        notifyItemRangeChanged(0, mRebinderButtons.length);
        mOldState = mGrabState;
    }
}
