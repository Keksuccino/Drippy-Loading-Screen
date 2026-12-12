# Testing Guidelines

## Staying off the screen

Tests must never get in the way of the user. No test, unit test or in-game test, may open a window, put an icon in the Dock,
take the window focus, move or lock the mouse cursor, play audible sound or open anything in the browser.

- **Unit tests** run headless: the root `build.gradle` gives every `Test` task `java.awt.headless=true` and `apple.awt.UIElement=true`.
  Without headless mode, macOS puts the test JVM in the Dock as soon as a test loads AWT (fonts, images). Never remove these properties,
  and never start SDL, Swing or anything else that opens a window from a unit test.
- **In-game tests** only run in off-screen test clients, see below. Never launch a normal client (`runClient`) for testing.
- To check a new kind of test, watch `lsappinfo list` while it runs. No process of the test may show up there with `type="Foreground"`,
  which is what gets a Dock icon, and `lsappinfo front` must never switch to it.

## Off-screen test clients

Test clients must never show their window on screen, take focus away from the user or touch the mouse cursor. Drippy has a dev-only
off-screen mode for that, so always launch test clients through `offscreen_client.sh`:

```bash
JAVA_HOME=$(/usr/libexec/java_home -v 25) sh offscreen_client.sh fabric
JAVA_HOME=$(/usr/libexec/java_home -v 25) sh offscreen_client.sh neoforge
```

- The script runs the loader's client task (`runClient`, or `Client` for Forge) with the `DRIPPY_TEST_OFFSCREEN=true` environment variable.
  Extra arguments get passed on to Gradle.
- By default the client uses the `run_client` game directory. To test with a separate, clean game instance, set `DRIPPY_TEST_RUN_DIR`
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
- `MixinRenderSystem` makes SDL run the game as macOS background app, so it gets no Dock icon and can't get activated.
- Minecraft creates its window hidden and shows it in `Window#show()` once the game is set up. `MixinWindow` skips the `SDL_ShowWindow`
  call there, and keeps the window windowed, because SDL shows fullscreen windows.
- On NeoForge, `MixinEarlyWindowHandoff` (neoforge module) keeps the game window hidden too. NeoForge shows it earlier, in
  `EarlyWindowHandoff#completeWindowHandoff`, after the early loading screen handed over to Minecraft (also when there is no early loading screen).
  `Window#show()` still runs on NeoForge afterwards, so both hooks are needed.
- `MixinInputConstants` skips the game's mouse grab and release. SDL would move the real cursor even for the hidden window,
  for example when a test enters or leaves a world.
- Minecraft hides the real cursor through SDL while the last input was a keyboard one, and shows it again on mouse input.
  FancyMenu's off-screen mode (see above) skips both, so simulated key presses never hide the cursor of the user.

### Testing the early loading window

```bash
DRIPPY_TEST_EARLY_WINDOW=true JAVA_HOME=$(/usr/libexec/java_home -v 25) sh offscreen_client.sh neoforge
```

- With `DRIPPY_TEST_EARLY_WINDOW=true`, the script sets `earlyWindowControl = true` and `earlyWindowProvider = "drippy_early_window"`
  in `<game directory>/config/fml.toml` for the run instead, so NeoForge opens Drippy's early window. The NeoForge client task copies
  the current `earlywindow` jar into the `mods` folder of the game directory before every launch.
- The early window opens before any mod code or mixin runs, so it has its own off-screen mode
  (`earlywindow/.../window/offscreen/EarlyWindowOffscreenMode`). It reads the same `DRIPPY_TEST_OFFSCREEN` variable and only works in
  a development launch. It makes SDL run the game as macOS background app before its SDL init, so the game gets no Dock icon or
  menu bar and can't get activated, also after the handover, because SDL only sets that up once. It creates the window hidden and
  not focusable, keeps it windowed and only logs its error dialogs.
- Minecraft creates its own window. At the handover (`handOverToMinecraft`), Drippy's early window stops its render thread and gets destroyed,
  and NeoForge moves and sizes the hidden game window like the early window, then shows it. Drippy's `MixinEarlyWindowHandoff` keeps it
  hidden (see "How it works" above). The early loading screen keeps drawing on the game window, through the render backend Minecraft hands over,
  until NeoForge closes it right before Minecraft's loading screen shows up. The game log contains
  `[DRIPPY LOADING SCREEN] The early loading screen keeps drawing on Minecraft's window` when it does.
- The game log contains `[DRIPPY LOADING SCREEN] Off-screen test client mode is active! The early loading window stays hidden and unfocused.`
  when the mode works.
- To see what the early window renders, set `DRIPPY_TEST_EARLY_WINDOW_CAPTURE_DIR` to an absolute directory path. The hidden window has
  no usable default framebuffer on every platform, so in off-screen mode `EarlyWindowFrameCapture` (next to `EarlyWindowOffscreenMode`)
  renders a frame into its own framebuffer every 2 seconds and saves it as `early_window_<number>.png` in that directory, up to 30 frames
  per launch, until the handover. `DRIPPY_TEST_EARLY_WINDOW_CAPTURE_INTERVAL_MS` changes the interval, for example to see the short loading phases.
  The captures have the size of the window's framebuffer and are the right way up. The game log contains
  `[DRIPPY LOADING SCREEN] Captured early window frame: <file>` for every capture.
  After the handover, the early window draws through the render backend of Minecraft, which can't read textures back, so the capture ends there.
  To check those frames, read the presented texture back from game code, for example with a temporary mixin into NeoForge's
  `RenderPearlRenderBackend#presentTexture` that copies it into a buffer with renderpearl's `CommandEncoder#copyTextureToBuffer`,
  like `Screenshot#takeScreenshot` does.
  ```bash
  DRIPPY_TEST_EARLY_WINDOW=true DRIPPY_TEST_RUN_DIR=run_client_test DRIPPY_TEST_EARLY_WINDOW_CAPTURE_DIR="$PWD/run_client_test/early_window_captures" JAVA_HOME=$(/usr/libexec/java_home -v 25) sh offscreen_client.sh neoforge
  ```
- The early window reads Drippy's options before Drippy itself runs, so options for the early window of a test run have to be in
  `<game directory>/config/drippyloadingscreen/options.txt` before the launch.
- To test failed mod loading, use a separate game directory and put a mod with a missing dependency into its `mods` folder, for example
  a jar that only contains a `META-INF/neoforge.mods.toml` with `modLoader = "lowcodefml"` and a required dependency on a mod that
  doesn't exist.
  NeoForge then shows its fatal error screen in the early window (`ErrorDisplay.fatal`) and never starts Minecraft, so no Drippy
  code (and no test code) runs in the game. `jstack <game pid>` shows the main thread in `ErrorDisplay.fatal` while that screen is open.
  Check the game log and the `crash-reports` folder, then stop the Java process of the game. Remove the test mod afterwards.

### Writing in-game tests

- The game still renders into its render targets, so screenshots (`Screenshot.grab()`, `Screenshot.takeScreenshot()`) work as usual.
- The hidden window gets no input from the OS. Simulate input through the game's real input handlers instead,
  for example `KeyboardHandler#keyPress` with the key of the `KeyMapping` you want to trigger.
  Mouse positions are window coordinates (GUI coordinates times `Window#getScreenWidth()` divided by `#getGuiScaledWidth()`).
- Mouse moves and drags only reach the screen while `Minecraft#isWindowActive()` is true (`MouseHandler#onMove` and
  `#handleAccumulatedMovement` check it). It reads `Window#isFocused()`, which starts as `true` and only changes through focus events
  of the window, so simulated moves and drags work as they are. If a test sees them ignored, check `isWindowActive()` first.
  Mouse buttons and scrolling don't depend on it.
- The game still keeps track of the mouse being grabbed or released, only the real cursor stays untouched.
  Never call window or cursor functions of SDL from test code (showing, raising or focusing the window, moving the cursor).
- There is no window to close, so test code has to call `Minecraft#stop()` when it's done. If a run hangs, stop the Java process
  of the game. The script restores the configs once its Gradle run returns.
