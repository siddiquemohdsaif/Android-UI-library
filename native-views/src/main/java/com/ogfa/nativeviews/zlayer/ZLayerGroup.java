package com.ogfa.nativeviews.zlayer;

import android.graphics.Canvas;
import android.graphics.RectF;
import android.util.Log;
import android.text.Editable;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;

import com.ogfa.nativeviews.component.Component;
import com.ogfa.nativeviews.component.BackHandler;
import com.ogfa.nativeviews.component.ComponentHost;
import com.ogfa.nativeviews.text.Text;
import com.ogfa.nativeviews.textfield.TextField;
import com.ogfa.nativeviews.textfield.TextFieldHost;
import com.ogfa.nativeviews.textfield.TextInputCoordinator;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

public final class ZLayerGroup implements ComponentHost, TextFieldHost,
        NestedComponentHost,
        ZLayerOwner, AutoCloseable {
    private static final String TEXT_INPUT_TAG = "TextFieldInput";
    private final View hostView;
    private final ArrayList<ZLayer> layers = new ArrayList<>();
    private final Map<String, ZLayer> layersById = new LinkedHashMap<>();
    private final Map<String, Component> componentsById = new LinkedHashMap<>();
    private final TextInputCoordinator textInput;
    private Component touchTarget;
    private ZLayer touchLayer;
    private boolean blockedGesture;
    private boolean textFieldDismissGesture;
    private boolean autoInvalidate = true;
    private boolean released;

    public ZLayerGroup(View hostView) {
        this.hostView = Objects.requireNonNull(hostView, "Host view cannot be null.");
        textInput = new TextInputCoordinator(hostView);
    }

    public ZLayer addLayer(String id) {
        ensureActive();
        if (layersById.containsKey(id)) throw new IllegalArgumentException(
                "Duplicate layer ID: " + id);
        ZLayer layer = new ZLayer(this, id);
        layers.add(layer);
        layersById.put(layer.getId(), layer);
        invalidateComponent();
        return layer;
    }

    public ZLayer findLayer(String id) { ensureActive(); return layersById.get(id); }
    public boolean containsLayer(String id) { return findLayer(id) != null; }
    public int getLayerCount() { ensureActive(); return layers.size(); }

    public boolean removeLayer(String id) {
        ensureActive();
        ZLayer layer = layersById.remove(id);
        if (layer == null) return false;
        if (touchTarget != null && layer.contains(touchTarget.getId())) cancelTouch();
        layer.clear();
        layers.remove(layer);
        return true;
    }

    public void bringLayerToFront(String id) { moveLayer(id, layers.size() - 1); }
    public void sendLayerToBack(String id) { moveLayer(id, 0); }
    public int getLayerIndex(String id) { return layers.indexOf(requireLayer(id)); }
    public void setLayerIndex(String id, int index) {
        if (index < 0 || index >= layers.size()) throw new IndexOutOfBoundsException(
                "Layer index: " + index);
        moveLayer(id, index);
    }

    public void moveLayerAbove(String id, String referenceId) {
        ZLayer reference = requireLayer(referenceId);
        ZLayer layer = requireLayer(id);
        layers.remove(layer);
        layers.add(layers.indexOf(reference) + 1, layer);
        invalidateComponent();
    }

    public void moveLayerBelow(String id, String referenceId) {
        ZLayer reference = requireLayer(referenceId);
        ZLayer layer = requireLayer(id);
        layers.remove(layer);
        layers.add(Math.max(0, layers.indexOf(reference)), layer);
        invalidateComponent();
    }

    public Component findComponent(String id) {
        ensureActive();
        return componentsById.get(id);
    }

    public <T extends Component> T findComponent(String id, Class<T> type) {
        Component component = findComponent(id);
        return type.isInstance(component) ? type.cast(component) : null;
    }

    public boolean moveComponent(String id, String targetLayerId) {
        Component component = componentsById.get(id);
        ZLayer target = layersById.get(targetLayerId);
        if (component == null || target == null) return false;
        for (ZLayer layer : layers) {
            if (layer.contains(id)) {
                // Preserve the instance without releasing it.
                layer.detachForMove(component);
                target.attachMoved(component);
                invalidateComponent();
                return true;
            }
        }
        return false;
    }

    public void draw(Canvas canvas) {
        ensureActive();
        for (ZLayer layer : layers) layer.draw(canvas);
        for (Component component : componentsById.values()) {
            if (component instanceof Text) ((Text) component).drawMagnifier(canvas);
        }
        TextField focusedField = textInput.getFocusedField();
        if (focusedField != null) {
            focusedField.drawMagnifier(canvas);
            hostView.postInvalidateDelayed(focusedField.getCursorBlinkIntervalMs());
        }
        if (autoInvalidate && !componentsById.isEmpty()) {
            hostView.postInvalidateOnAnimation();
        }
    }

    public boolean onTouchEvent(MotionEvent event) {
        ensureActive();
        if (onPreDispatchTouchEvent(event)) return true;
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            cancelTouch();
            blockedGesture = false;
            for (int i = layers.size() - 1; i >= 0; i--) {
                ZLayer layer = layers.get(i);
                touchTarget = layer.dispatchDown(event);
                if (touchTarget != null) {
                    touchLayer = layer;
                    return true;
                }
                if (layer.isVisible() && layer.isEnabled()
                        && (layer.getTouchPolicy() == ZLayer.TouchPolicy.MODAL
                        || (layer.getTouchPolicy() == ZLayer.TouchPolicy.BLOCK_BELOW
                        && layer.containsPoint(event.getX(), event.getY())))) {
                    blockedGesture = true;
                    return true;
                }
            }
            textInput.clearFocus();
            return false;
        }
        if (blockedGesture) {
            if (event.getActionMasked() == MotionEvent.ACTION_UP
                    || event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                blockedGesture = false;
            }
            return true;
        }
        if (touchTarget == null) return false;
        Component target = touchTarget;
        boolean handled = touchLayer == null
                ? target.onTouchEvent(event)
                : touchLayer.dispatchTo(target, event);
        if (event.getActionMasked() == MotionEvent.ACTION_UP
                || event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
            touchTarget = null;
            touchLayer = null;
        }
        return handled;
    }

    private void clearTextSelectionsOutside(float x, float y) {
        for (Component component : componentsById.values()) {
            if (component instanceof Text) {
                Text text = (Text) component;
                if (text.hasSelection() && !text.containsSelectionTouchOnHost(x, y)) {
                    text.clearSelection();
                }
            }
        }
    }

    /**
     * Runs before a host ViewGroup dispatches to its Android child views. Plain
     * View hosts do not need to call this directly because {@link #onTouchEvent}
     * already does so.
     */
    public boolean onPreDispatchTouchEvent(MotionEvent event) {
        ensureActive();
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            clearTextSelectionsOutside(event.getX(), event.getY());
            textFieldDismissGesture = dismissFocusedTextFieldBeforeOutsideTouch(event);
        }
        if (!textFieldDismissGesture) return false;
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            textFieldDismissGesture = false;
        }
        return true;
    }

    private boolean dismissFocusedTextFieldBeforeOutsideTouch(MotionEvent event) {
        TextField focusedField = textInput.getFocusedField();
        if (focusedField == null) return false;

        RectF focusedBounds = new RectF(focusedField.getBounds());
        float localX = event.getX();
        float localY = event.getY();
        for (ZLayer layer : layers) {
            if (layer.contains(focusedField.getId())) {
                focusedBounds.offset(layer.getTranslationX(), layer.getTranslationY());
                localX -= layer.getTranslationX();
                localY -= layer.getTranslationY();
                break;
            }
        }
        boolean insideBounds = focusedBounds.contains(event.getX(), event.getY());
        boolean onHandle = focusedField.containsSelectionHandle(localX, localY);
        boolean inside = insideBounds || onHandle;
        Log.d(TEXT_INPUT_TAG, "event=touch_down focused=" + focusedField.getId()
                + " x=" + event.getX() + " y=" + event.getY()
                + " bounds=" + focusedBounds + " insideBounds=" + insideBounds
                + " onHandle=" + onHandle + " inside=" + inside);
        if (inside) return false;

        // Let the new field handle this same gesture. Clearing focus here hides
        // the IME and consumes the tap before the other field can receive it.
        for (ZLayer layer : layers) {
            if (!layer.isVisible() || !layer.isEnabled()) continue;
            for (Component component : layer.getComponents()) {
                if (!(component instanceof TextField) || component == focusedField
                        || !component.isVisible() || !component.isEnabled()) continue;
                RectF bounds = component.getBounds();
                bounds.offset(layer.getTranslationX(), layer.getTranslationY());
                if (bounds.contains(event.getX(), event.getY())) return false;
            }
        }

        Log.d(TEXT_INPUT_TAG, "event=outside_touch_clear_focus field=" + focusedField.getId());
        textInput.clearFocus();
        return true;
    }

    /** Dispatches Back to the topmost visible, enabled Back-aware component. */
    public boolean onBackPressed() {
        ensureActive();
        for (int layerIndex = layers.size() - 1; layerIndex >= 0; layerIndex--) {
            ZLayer layer = layers.get(layerIndex);
            if (!layer.isVisible() || !layer.isEnabled()) continue;
            java.util.List<Component> components = layer.getComponents();
            for (int index = components.size() - 1; index >= 0; index--) {
                Component component = components.get(index);
                if (component.isVisible() && component.isEnabled()
                        && component instanceof BackHandler
                        && ((BackHandler) component).onBackPressed()) {
                    return true;
                }
            }
        }
        return false;
    }

    public InputConnection onCreateInputConnection(EditorInfo attrs) {
        return textInput.onCreateInputConnection(attrs);
    }
    public boolean onCheckIsTextEditor() { return textInput.hasFocusedField(); }
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        return textInput.onKeyDown(keyCode, event);
    }
    public TextField getFocusedTextField() { return textInput.getFocusedField(); }
    public ZLayerGroup setAutoInvalidate(boolean value) { autoInvalidate = value; return this; }
    public boolean isAutoInvalidate() { return autoInvalidate; }

    public void clear() {
        ensureActive();
        cancelTouch();
        textFieldDismissGesture = false;
        for (ZLayer layer : new ArrayList<>(layers)) layer.clear();
        layers.clear();
        layersById.clear();
        componentsById.clear();
        textInput.clear();
        invalidateComponent();
    }

    public void release() {
        if (released) return;
        clear();
        released = true;
    }
    @Override public void close() { release(); }
    @Override public View getHostView() { return hostView; }
    @Override public void invalidateComponent() { if (!released) hostView.invalidate(); }
    @Override public void postInvalidateComponentOnAnimation() {
        if (!released) hostView.postInvalidateOnAnimation();
    }
    @Override public boolean requestFocus(TextField field) {
        return textInput.requestFocus(field);
    }
    @Override public void clearFocus(TextField field) { textInput.clearFocus(field); }
    @Override public void restartInput() { textInput.restartInput(); }
    @Override public void updateSelection(TextField field) { textInput.updateSelection(field); }
    @Override public void showSelectionActionMode(TextField field) {
        float translationX = 0f;
        float translationY = 0f;
        for (ZLayer layer : layers) {
            if (layer.contains(field.getId())) {
                translationX = layer.getTranslationX();
                translationY = layer.getTranslationY();
                break;
            }
        }
        textInput.showSelectionActionMode(field, translationX, translationY);
    }
    @Override public void hideSelectionActionMode(TextField field) {
        textInput.hideSelectionActionMode(field);
    }
    @Override public void showInsertionActionMode(TextField field) {
        float translationX = 0f;
        float translationY = 0f;
        for (ZLayer layer : layers) {
            if (layer.contains(field.getId())) {
                translationX = layer.getTranslationX();
                translationY = layer.getTranslationY();
                break;
            }
        }
        textInput.showInsertionActionMode(field, translationX, translationY);
    }

    @Override
    public void registerLayerComponent(Component component) {
        ensureActive();
        Objects.requireNonNull(component, "Component cannot be null.");
        String id = component.getId();
        if (id == null || id.trim().isEmpty()) throw new IllegalArgumentException(
                "Component ID cannot be null or blank.");
        if (componentsById.containsKey(id)) throw new IllegalArgumentException(
                "Duplicate component ID: " + id);
        component.attach(this);
        componentsById.put(id, component);
        if (component instanceof TextField) textInput.register((TextField) component);
    }

    @Override
    public void unregisterLayerComponent(Component component) {
        componentsById.remove(component.getId());
        if (component instanceof TextField) textInput.unregister(component.getId());
        if (touchTarget == component) cancelTouch();
    }

    /**
     * Registers a child that is drawn by a composite component.
     */
    public void registerNestedComponent(Component component) {
        ensureActive();
        Objects.requireNonNull(component, "Component cannot be null.");
        String id = component.getId();
        if (id == null || id.trim().isEmpty()) {
            throw new IllegalArgumentException(
                    "Component ID cannot be null or blank."
            );
        }
        if (componentsById.containsKey(id)) {
            throw new IllegalArgumentException("Duplicate component ID: " + id);
        }
        componentsById.put(id, component);
        if (component instanceof TextField) {
            textInput.register((TextField) component);
        }
    }

    public void unregisterNestedComponent(Component component) {
        unregisterLayerComponent(component);
    }

    @Override
    public float normalizeLayerTranslationY(float requestedTranslationY) {
        int[] location = new int[2];
        hostView.getLocationOnScreen(location);
        int displayBottom = hostView.getResources().getDisplayMetrics().heightPixels;
        int obscuredBelowHost = Math.max(
                0, displayBottom - location[1] - hostView.getHeight());
        int keyboardThreshold = Math.round(
                160f * hostView.getResources().getDisplayMetrics().density);
        float normalized = ImeTranslationProfile.normalize(
                requestedTranslationY, obscuredBelowHost, keyboardThreshold,
                textInput.hasFocusedField());
        if (normalized != requestedTranslationY) {
            Log.d("ImeTranslationProfile", "requested=" + requestedTranslationY
                    + " normalized=" + normalized + " obscured=" + obscuredBelowHost
                    + " threshold=" + keyboardThreshold);
        }
        return normalized;
    }

    @Override
    public void invalidateLayer() {
        invalidateComponent();
    }

    private void cancelTouch() {
        blockedGesture = false;
        if (touchTarget != null) {
            long now = android.os.SystemClock.uptimeMillis();
            MotionEvent cancel = MotionEvent.obtain(now, now,
                    MotionEvent.ACTION_CANCEL, 0f, 0f, 0);
            if (touchLayer == null) {
                touchTarget.onTouchEvent(cancel);
            } else {
                touchLayer.dispatchTo(touchTarget, cancel);
            }
            cancel.recycle();
            touchTarget = null;
        }
        touchLayer = null;
    }
    private ZLayer requireLayer(String id) {
        ZLayer layer = layersById.get(id);
        if (layer == null) throw new IllegalArgumentException("Unknown layer: " + id);
        return layer;
    }
    private void moveLayer(String id, int index) {
        ZLayer layer = requireLayer(id);
        layers.remove(layer);
        layers.add(Math.max(0, Math.min(index, layers.size())), layer);
        invalidateComponent();
    }
    private void ensureActive() {
        if (released) throw new IllegalStateException("ZLayerGroup has been released.");
    }
}
