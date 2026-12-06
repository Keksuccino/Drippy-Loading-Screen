# Testing Guidelines

## Staying off the screen

Tests must never get in the way of the user. No test, unit test or in-game test, may open a window, put an icon in the Dock,
take the window focus, move or lock the mouse cursor, play audible sound or open anything in the browser.

- **Unit tests** run headless: the root `build.gradle` gives every `Test` task `java.awt.headless=true` and `apple.awt.UIElement=true`.
  Without headless mode, macOS puts the test JVM in the Dock as soon as a test loads AWT (fonts, images). Never remove these properties,
  and never start GLFW, Swing or anything else that opens a window from a unit test.
- **In-game tests** only run in off-screen test clients, see below. Never launch a normal client (`runClient`) for testing.
- To check a new kind of test, watch `lsappinfo list` while it runs. No process of the test may show up there with `type="Foreground"`,
  which is what gets a Dock icon, and `lsappinfo front` must never switch to it.

## Off-screen test clients

Test clients must never show their window on screen, take focus away from the user or touch the mouse cursor. Drippy has a dev-only
off-screen mode for that, so always launch test clients through `offscreen_client.sh`:

```bash
JAVA_HOME=$(/usr/libexec/java_home -v 21) sh offscreen_client.sh fabric
JAVA_HOME=$(/usr/libexec/java_home -v 21) sh offscreen_client.sh neoforge
```

- The script runs the loader's client task (`runClient`, or `Client` for Forge) with the `DRIPPY_TEST_OFFSCREEN=true` environment variable.
  Extra arguments get passed on to Gradle.
- By default the client uses the `fabric/run_client` game directory for Fabric and `run_client` for NeoForge. To test with a separate,
  clean game instance, set `DRIPPY_TEST_RUN_DIR`
  to a folder name in the project root, for example `DRIPPY_TEST_RUN_DIR=run_client_test`. The script passes it to the loader build
  scripts as the `drippy_client_run_dir` Gradle property. Git ignores `run_client_*` folders.
- Off-screen clients of the same game directory run one at a time, guarded by a lock in the game directory, because they would
  overwrite each other's config backups and game files. The script compiles the loader before waiting for the lock.
- For (Neo)Forge, it also sets `earlyWindowControl = false` in `<game directory>/config/fml.toml` for the run.
  The early loading window opens before any mod code runs, so the FML config is the only way to keep it closed.
  This also keeps Drippy's own early loading window (the `earlywindow` module) closed. To test that window, see
  "Testing the early loading window" below.
- It sets `soundCategory_master:0.0` in `<game directory>/options.txt` for the run, so test clients stay silent.
- All of these files get restored when the script exits.
- The game log contains `[DRIPPY LOADING SCREEN] Off-screen test client mode is active!` when the mode works.
- **Important:** Test clients must never open anything in the browser of the user. The script also sets `FANCYMENU_TEST_OFFSCREEN=true`,
  which switches on FancyMenu's own off-screen mode (the log then contains `[FANCYMENU] Off-screen test client mode is active!`).
  In that mode, FancyMenu never opens its "Welcome to FancyMenu!" window, because closing it in any way opens the FancyMenu docs
  in the browser, and it only logs links instead of opening them. Never open or close the Welcome window from test code,
  and never open links some other way.

### How it works

- `util/window/OffscreenTestClient` reads the environment variable. The mode only works in a development environment.
- `MixinGLX` disables the macOS menu bar before GLFW starts, so the game gets no Dock icon and can't get activated.
- `MixinWindow` creates the game window hidden and unfocused, and keeps it windowed, because GLFW always shows fullscreen windows.
- `MixinInputConstants` skips the game's mouse grab and release, so the real cursor never gets moved or locked,
  for example when a test enters or leaves a world.

### Testing the early loading window

```bash
DRIPPY_TEST_EARLY_WINDOW=true JAVA_HOME=$(/usr/libexec/java_home -v 21) sh offscreen_client.sh neoforge
```

- With `DRIPPY_TEST_EARLY_WINDOW=true`, the script sets `earlyWindowControl = true` and `earlyWindowProvider = "drippy_early_window"`
  in `<game directory>/config/fml.toml` for the run instead, so NeoForge opens Drippy's early window. The NeoForge client task copies
  the current `earlywindow` jar into the `mods` folder of the game directory before every launch.
- The early window opens before any mod code or mixin runs, so it has its own off-screen mode
  (`earlywindow/.../window/offscreen/EarlyWindowOffscreenMode`). It reads the same `DRIPPY_TEST_OFFSCREEN` variable and only works in
  a development launch. It disables the macOS menu bar before its GLFW init, creates the window hidden and unfocused, keeps it windowed
  and only logs its error dialogs. NeoForge hands this window over to Minecraft, so the game window stays hidden too, even when
  Drippy's own mod doesn't get loaded.
- The game log contains `[DRIPPY LOADING SCREEN] Off-screen test client mode is active! The early loading window stays hidden and unfocused.`
  when the mode works.
- To see what the early window renders, set `DRIPPY_TEST_EARLY_WINDOW_CAPTURE_DIR` to an absolute directory path. The hidden window has
  no usable default framebuffer on every platform, so in off-screen mode `EarlyWindowFrameCapture` (next to `EarlyWindowOffscreenMode`)
  renders a frame into its own framebuffer every 2 seconds and saves it as `early_window_<number>.png` in that directory, up to 30 frames
  per launch. `DRIPPY_TEST_EARLY_WINDOW_CAPTURE_INTERVAL_MS` changes the interval, for example to see the short loading phases.
  The captures have the size of the window's framebuffer and are the right way up. Frames the early window draws on Minecraft's thread
  after the handoff get captured too. The game log contains `[DRIPPY LOADING SCREEN] Captured early window frame: <file>` for every capture.
  ```bash
  DRIPPY_TEST_EARLY_WINDOW=true DRIPPY_TEST_RUN_DIR=run_client_test DRIPPY_TEST_EARLY_WINDOW_CAPTURE_DIR="$PWD/run_client_test/early_window_captures" JAVA_HOME=$(/usr/libexec/java_home -v 21) sh offscreen_client.sh neoforge
  ```
- The early window reads Drippy's options before Drippy itself runs, so options for the early window of a test run have to be in
  `<game directory>/config/drippyloadingscreen/options.txt` before the launch.
- To test failed mod loading, use a separate game directory and put a mod with a missing dependency into its `mods` folder, for example
  a jar that only contains a `META-INF/neoforge.mods.toml` with `modLoader = "lowcodefml"` and a required dependency on a mod that
  doesn't exist.
  NeoForge then only loads Minecraft and itself, so no Drippy code (and no test code) runs in the game. Drippy's early window hands
  over to the Vanilla loading overlay, and Minecraft shows NeoForge's loading error screen. NeoForge logs
  `Crash report saved to ./crash-reports/crash-<date>-fml.txt` right before it shows that screen.
  Check the game log and the `crash-reports` folder, then stop the Java process of the game. Remove the test mod afterwards.

### Writing in-game tests

- The game still renders into its render targets, so screenshots (`Screenshot.grab()`, `Screenshot.takeScreenshot()`) work as usual.
- The hidden window gets no input from the OS. Simulate input through the game's real input handlers instead,
  for example `KeyboardHandler#keyPress` with the key of the `KeyMapping` you want to trigger.
  `MouseHandler#onMove`, `#onPress` and `#onScroll`, and `KeyboardHandler#charTyped` are private in this version,
  so test code calls them through a temporary invoker mixin.
  Mouse positions are window coordinates (GUI coordinates times `Window#getScreenWidth()` divided by `#getGuiScaledWidth()`).
- Mouse moves and drags only reach the screen while `Minecraft#isWindowActive()` is true (`MouseHandler#onMove` and
  `#handleAccumulatedMovement` check it). The Minecraft constructor sets it to `true` right after creating the window, and only focus
  events of the window change it, so simulated moves and drags work as they are. If a test sees them ignored, check
  `isWindowActive()` first. Mouse buttons and scrolling don't depend on it.
- The game still keeps track of the mouse being grabbed or released, only the real cursor stays untouched.
  Never call window or cursor functions of GLFW from test code (showing, raising or focusing the window, moving the cursor).
- There is no window to close, so test code has to call `Minecraft#stop()` when it's done. If a run hangs, stop the Java process
  of the game. The script restores the configs once its Gradle run returns.
