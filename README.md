# Native Views

Native Views is an Android Canvas UI SDK published under:

```text
com.ogfa.nativeviews
```

It is designed for custom `View` and game-style Canvas interfaces that need
Figma-based positioning, native Android text/input, layered animation, deterministic
drawing order, touch dispatch, and explicit resource cleanup without XML layouts.

This README covers SDK integration, architecture, component status, build commands,
and documentation navigation. Each implemented component has its own detailed guide
with its complete API and examples.

## Requirements

```text
Minimum Android SDK: 24
Java source level:    11
Default Figma width:  1080
```

The parent Android application supplies AndroidX. The fat AAR intentionally does not
embed AppCompat or other AndroidX classes.

## Add the fat AAR

Copy:

```text
native-views-release.aar
```

into:

```text
app/libs/native-views-release.aar
```

Add it to the consuming application's `build.gradle`.

### Parent app already uses OkHttp

Keep the application's existing OkHttp dependency. It supplies Okio, so do not add
another Okio version only for Native Views:

```groovy
dependencies {
    implementation files('libs/native-views-release.aar')
    implementation 'androidx.appcompat:appcompat:1.7.1'

    // Keep the OkHttp version already selected by the parent application.
    implementation 'com.squareup.okhttp3:okhttp:<your-version>'
}
```

### Parent app does not use OkHttp

Declare Okio explicitly because Lottie uses it to parse local/offline JSON assets:

```groovy
dependencies {
    implementation files('libs/native-views-release.aar')
    implementation 'androidx.appcompat:appcompat:1.7.1'
    implementation 'com.squareup.okio:okio:1.17.4'
}
```

The fat AAR embeds:

- Lottie `6.0.0`;
- Android GIF Drawable `1.2.32` (16 KB page size compatible native binaries);
- ReLinker.

Do not declare Lottie or Android GIF Drawable again when consuming the fat AAR.
AndroidX, OkHttp, and Okio are intentionally excluded to prevent conflicts with
versions already selected by the parent application. Keep the parent's existing
OkHttp dependency when networking is used; it supplies Okio. When the parent does
not use OkHttp, declare only the compatible Okio dependency shown above for Lottie.

A normal debug build may compile when Okio is absent because Android resolves these
classes when the Lottie parser is reached. Do not rely on that behavior: loading a
Lottie asset can fail at runtime, and an R8-enabled release build reports the missing
Okio classes. The AAR includes the consumer rule required for Okio 1.x's optional
`javax.annotation.Nullable` metadata, so this configuration supports
`minifyEnabled true` without application-specific warning rules.

## Consume the Gradle module

When this repository is included as a multi-module project:

```groovy
dependencies {
    implementation project(':native-views')
    implementation 'androidx.appcompat:appcompat:1.7.1'
}
```

The normal `native-views` module declares its animation libraries through Gradle.
Use `native-views-fat` only to build the portable all-in-one AAR.

## Component documentation

### Implemented UI components

| Component | Purpose | Detailed guide |
|---|---|---|
| `Text` | Native non-editable Canvas text with optional click | [TEXT.md](docs/components/TEXT.md) |
| `TextField` | Native Canvas editor and Android IME bridge | [TEXT_FIELD.md](docs/components/TEXT_FIELD.md) |
| `Button` | Image-backed composite with optional native text | [BUTTON.md](docs/components/BUTTON.md) |
| `Image` | Standalone Canvas bitmap with scaling and optional click | [IMAGE.md](docs/components/IMAGE.md) |
| `Card` | Rounded color/image container with nested ZLayer and outside shadow | [CARD.md](docs/components/CARD.md) |
| `ComponentList` | Virtualized vertical/horizontal list with reusable layered items | [COMPONENT_LIST.md](docs/components/COMPONENT_LIST.md) |
| `Dialog` | Modal dim overlay with layered Card surface, Back handling, and transitions | [DIALOG.md](docs/components/DIALOG.md) |
| `Switch` | Color or bitmap-rendered selectable control with tap/drag interaction | [SWITCH.md](docs/components/SWITCH.md) |
| `CheckBox` | Two/three-state color or bitmap selectable control | [CHECKBOX.md](docs/components/CHECKBOX.md) |
| `RadioButton` | Standalone/grouped color or bitmap exclusive selection | [RADIO_BUTTON.md](docs/components/RADIO_BUTTON.md) |
| `Progress` | Native linear/circular or cached GIF/Lottie progress indicator | [PROGRESS.md](docs/components/PROGRESS.md) |
| `ZLayerContainer` | Bounded nested layers that compose any components as one unit | [Z_LAYER_CONTAINER.md](docs/components/Z_LAYER_CONTAINER.md) |
| `ZLayerGroup` / `ZLayer` | Mixed-component scene, z-order, touch, and IME owner | [Z_LAYER.md](docs/components/Z_LAYER.md) |

### Supporting utilities

| Utility | Purpose | Detailed guide |
|---|---|---|
| Bundled fonts | Inter, Montserrat, Roboto, and Lilita One resources | [FONTS.md](docs/utilities/FONTS.md) |
| Bitmap text utilities | Bitmap-font and Android-font bitmap generation/composition | [TEXT_BITMAP_UTILITIES.md](docs/utilities/TEXT_BITMAP_UTILITIES.md) |
| `Position` and `Size` | Figma-to-runtime region conversion | Covered by each component guide |
| `FigmaConfig` | App-wide Figma reference width and conversion scale | [FIGMA_CONFIG.md](docs/utilities/FIGMA_CONFIG.md) |
| `NativeViewsSoundPlayer` | Bundled component-click sound | Used by interactive components |

### Animator components

| Roadmap component | Current implementation |
|---|---|
| `AfterEffectAnimator` | Timeline Canvas component | [AFTER_EFFECT_ANIMATOR.md](docs/components/AFTER_EFFECT_ANIMATOR.md) |
| `DynamicViewAnimator` | Programmatic Canvas animation component | [DYNAMIC_VIEW_ANIMATOR.md](docs/components/DYNAMIC_VIEW_ANIMATOR.md) |
| `LottieAnimator` | Cached Lottie Canvas component | [LOTTIE_ANIMATOR.md](docs/components/LOTTIE_ANIMATOR.md) |
| `GifAnimator` | Cached GIF Canvas component | [GIF_ANIMATOR.md](docs/components/GIF_ANIMATOR.md) |

See [GOAL_BLUEPRINT.md](GOAL_BLUEPRINT.md) for the architecture, requirements, delivery
order, and definition of done.

## Shared region model

Every visual component targets the same two region forms:

```java
// Figma/design-space layout
new Component.Builder(..., position, size);

// Direct runtime-pixel layout
new Component.Builder(..., rectF);
```

The region form does not change styling units. Unsuffixed dimensional styling
methods always use Figma/design units, while methods ending in `Px` always use
exact runtime pixels:

```java
.setPadding(24f, 12f)       // Figma units
.setPaddingPx(24f, 12f)     // exact runtime pixels
```

`Position` defines horizontal/vertical anchors and Figma margins:

```java
Position position = new Position(
        hostView,
        Position.HorizontalMarginFrom.LEFT,
        Position.VerticalMarginFrom.TOP,
        20f,
        90f
);
```

`Size` defines Figma element dimensions:

```java
Size size = new Size(100f, 50f);
```

The uniform scale is derived only from the measured host width:

```text
scale = runtime host width / Figma reference width
```

With the default reference width of `1080`, a `1440`-wide host produces:

```text
scale  = 1440 / 1080 = 1.3333
left   = 20  × 1.3333 = 26.67
top    = 90  × 1.3333 = 120
width  = 100 × 1.3333 = 133.33
height = 50  × 1.3333 = 66.67
```

Resolved bounds:

```java
RectF(
        26.67f,
        120f,
        160f,
        186.67f
);
```

The runtime device height does not affect scale. It is used only to resolve a
bottom-anchored position.

Direct conversion:

```java
RectF bounds = position.toRectF(size);
RectF bounds = position.toRectF(hostView, size);
```

Configure the application reference width when the design file uses another
frame width:

```java
FigmaConfig.setDefault(new FigmaConfig(1440f));
```

`Position` captures the current immutable configuration. Components using an
explicit `RectF` capture the current default configuration for their unsuffixed
styling dimensions. All Figma measurements use the same width-derived scale. See
[FIGMA_CONFIG.md](docs/utilities/FIGMA_CONFIG.md).

## Shared Canvas lifecycle

A `ZLayerGroup` is created once with the host:

```java
private final ZLayerGroup ui = new ZLayerGroup(this);
private final ZLayer content = ui.addLayer("content");
```

Create or rebuild components after measurement:

```java
@Override
protected void onSizeChanged(
        int width,
        int height,
        int oldWidth,
        int oldHeight
) {
    super.onSizeChanged(width, height, oldWidth, oldHeight);
    content.clear();
    // Add components here.
}
```

Draw:

```java
@Override
protected void onDraw(Canvas canvas) {
    super.onDraw(canvas);
    ui.draw(canvas);
}
```

Forward touch when the group contains interactive elements:

```java
@Override
public boolean onTouchEvent(MotionEvent event) {
    return ui.onTouchEvent(event)
            || super.onTouchEvent(event);
}
```

Release with the host:

```java
@Override
protected void onDetachedFromWindow() {
    ui.release();
    super.onDetachedFromWindow();
}
```

Read the component-specific guides because animated components and TextFields have
additional lifecycle and input responsibilities managed by `ZLayerGroup`.

## Build the SDK

Build the normal library AAR:

```powershell
.\gradlew.bat :native-views:assembleRelease
```

Output:

```text
native-views/build/outputs/aar/native-views-release.aar
```

Build the fat AAR:

```powershell
.\gradlew.bat :native-views-fat:clean :native-views-fat:assembleRelease
```

Output:

```text
native-views-fat/build/outputs/aar/native-views-release.aar
```

The clean step refreshes embedded JNI libraries when their dependency version changes.
The consuming app must use this rebuilt AAR; an older copied AAR still contains the
4 KB aligned GIF library.

## Validate as an external AAR consumer

Copy the exact generated fat AAR into the sample app:

```powershell
Copy-Item `
  native-views-fat/build/outputs/aar/native-views-release.aar `
  app/libs/native-views-release.aar `
  -Force
```

Compile the app against that copied AAR:

```powershell
.\gradlew.bat :app:assembleDebug
```

This validates the same packaging path used by a separate parent project.

## Generated artifacts

Fat AAR:

```text
native-views-fat/build/outputs/aar/native-views-release.aar
```

Sample APK:

```text
app/build/outputs/apk/debug/app-debug.apk
```

Optional release copies may also be placed in:

```text
artifacts/
```

## Sample test activities

| Activity | Coverage |
|---|---|
| `TextTestActivity` | Both region paths, all bundled font resources, alignment, wrapping, ellipsis, style, runtime update, click cancellation |
| `TextFieldTestActivity` | IME, focus, cursor taps/dragging, selection, three screen positions, keyboard avoidance |
| `ImageTestActivity` | Both region paths, all scale types, bitmap replacement, runtime API, alpha, click, cleanup |
| `ZLayerContainerTestActivity` | Arbitrary nested components, child touch priority, parent interaction, movement, and cleanup |
| `SwitchTestActivity` | Figma/RectF regions, tap, drag, animation, styling, ripple, disabled state, and cleanup |
| `SwitchImageModeTestActivity` | Complex five-image and simple three-image rendering, transitions, drag policy, disabled assets, and ownership |
| `CheckBoxTestActivity` | Two/three-state color rendering, six-state images, Figma/Px regions, disabled appearance, callbacks, and cleanup |
| `RadioButtonTestActivity` | Required color/image groups, mutual exclusion, standalone/disabled states, Figma/Px geometry, and cleanup |
| `ProgressTestActivity` | Linear/circular determinate/indeterminate rendering, value animation, GIF auto-play, Lottie follow-progress, disabled/Px state, and cleanup |
| `AnimatorComponentsTestActivity` | GIF, Lottie, dynamic and After Effects as direct ZLayer components |
| `ZLayerTestActivity` | Mixed components, ordering, unique IDs, cross-layer movement, modal touch blocking, shared IME |

Example launch:

```powershell
adb shell am start -n `
  app.builderx.ogfa.androiduicomponents/.TextTestActivity
```

## Documentation convention

Every completed UI component must have:

```text
docs/components/COMPONENT_NAME.md
```

Its component guide contains:

- purpose and responsibility;
- packages and imports;
- every supported region constructor;
- complete host integration;
- builder and runtime API tables;
- callbacks and touch behavior;
- lifecycle and failure behavior;
- practical examples;
- dedicated test activity.

The root README remains the SDK overview, integration guide, component index, build
guide, and documentation entry point.
