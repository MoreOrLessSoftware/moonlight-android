package com.limelight;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.net.UnknownHostException;

import com.limelight.binding.PlatformBinding;
import com.limelight.binding.crypto.AndroidCryptoProvider;
import com.limelight.computers.ComputerManagerListener;
import com.limelight.computers.ComputerManagerService;
import com.limelight.grid.PcGridAdapter;
import com.limelight.grid.assets.DiskAssetLoader;
import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.nvstream.http.NvApp;
import com.limelight.nvstream.http.NvHTTP;
import com.limelight.nvstream.http.PairingManager;
import com.limelight.nvstream.http.PairingManager.PairState;
import com.limelight.nvstream.wol.WakeOnLanSender;
import com.limelight.preferences.AddComputerManually;
import com.limelight.preferences.GlPreferences;
import com.limelight.preferences.PreferenceConfiguration;
import com.limelight.preferences.StreamSettings;
import com.limelight.ui.AdapterFragment;
import com.limelight.ui.AdapterFragmentCallbacks;
import com.limelight.ui.OverridesView;
import com.limelight.ui.QuickLaunchView;
import com.limelight.update.UpdateChecker;
import com.limelight.utils.Dialog;
import com.limelight.utils.HelpLauncher;
import com.limelight.utils.ServerHelper;
import com.limelight.utils.SessionResumeManager;
import com.limelight.utils.ShortcutHelper;
import com.limelight.utils.SpinnerDialog;
import com.limelight.utils.UiHelper;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.Application;
import android.app.Service;
import android.content.ComponentName;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.opengl.GLSurfaceView;
import android.os.Build;
import android.os.Bundle;
import android.os.IBinder;
import android.os.PowerManager;
import android.preference.PreferenceManager;
import android.text.Html;
import android.view.ContextMenu;
import android.view.Display;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ContextMenu.ContextMenuInfo;
import android.view.View.OnClickListener;
import android.widget.AbsListView;
import android.widget.AdapterView;
import android.widget.AdapterView.OnItemClickListener;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.Toast;
import android.widget.AdapterView.AdapterContextMenuInfo;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;

import org.xmlpull.v1.XmlPullParserException;

import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

public class PcView extends Activity implements AdapterFragmentCallbacks, QuickLaunchView.QuickLaunchCallback, AppView.Host {
    private RelativeLayout noPcFoundLayout;
    // The app list shown in place of the PC grid, or null while showing PCs
    private volatile AppView appView;
    private static final String APP_LIST_UUID_STATE = "AppListUuid";
    // The PC whose app list to open once the service is bound: the one showing before this
    // activity was made again, or the last used one when the app starts
    private String initialAppListUuid;
    private CharSequence pcListTitle;
    private OnBackInvokedCallback appListBackCallback;
    private PcGridAdapter pcGridAdapter;
    private ShortcutHelper shortcutHelper;
    private ComputerManagerService.ComputerManagerBinder managerBinder;
    private boolean freezeUpdates, runningPolling, inForeground, completeOnCreateCalled;
    private int autoResumeNoGamePollCount = 0;
    // Whether the app came to the foreground at this activity, from being launched or from
    // another app, so it shows the refresh rate. Not when coming back from our own activities,
    // like a stream, or when made again by a configuration change.
    private static boolean showRefreshRateOnResume = false;
    private static boolean foregroundTrackerRegistered = false;
    private QuickLaunchView quickLaunchView;
    private OverridesView overridesView;
    
    private final ServiceConnection serviceConnection = new ServiceConnection() {
        public void onServiceConnected(ComponentName className, IBinder binder) {
            final ComputerManagerService.ComputerManagerBinder localBinder =
                    ((ComputerManagerService.ComputerManagerBinder)binder);

            // Wait in a separate thread to avoid stalling the UI
            new Thread() {
                @Override
                public void run() {
                    // Wait for the binder to be ready
                    localBinder.waitForReady();

                    // Now make the binder visible
                    managerBinder = localBinder;

                    // Start updates
                    startComputerUpdates();

                    // A PC shortcut launches us with the PC whose apps to show,
                    // or we were made again while showing a PC's apps, or the last
                    // used PC opens automatically
                    String intentAppListUuid = getIntent().getStringExtra(AppView.UUID_EXTRA);
                    final String appListUuid = intentAppListUuid != null ?
                            intentAppListUuid : initialAppListUuid;
                    if (appListUuid != null) {
                        runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                // Only open it once, not on every rebind
                                getIntent().removeExtra(AppView.UUID_EXTRA);
                                initialAppListUuid = null;

                                ComputerDetails computer = managerBinder != null ?
                                        managerBinder.getComputer(appListUuid) : null;
                                if (computer != null && !isFinishing()) {
                                    showAppList(computer, false, false);
                                }
                            }
                        });
                    }

                    // Force a keypair to be generated early to avoid discovery delays
                    new AndroidCryptoProvider(PcView.this).getClientCertificate();
                }
            }.start();
        }

        public void onServiceDisconnected(ComponentName className) {
            managerBinder = null;
        }
    };

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);

        // Only reinitialize views if completeOnCreate() was called
        // before this callback. If it was not, completeOnCreate() will
        // handle initializing views with the config change accounted for.
        // This is not prone to races because both callbacks are invoked
        // in the main thread.
        if (completeOnCreateCalled) {
            // Reinitialize views just in case orientation changed
            initializeViews();
        }
    }

    private final static int PAIR_ID = 2;
    private final static int UNPAIR_ID = 3;
    private final static int WOL_ID = 4;
    private final static int DELETE_ID = 5;
    private final static int RESUME_ID = 6;
    private final static int QUIT_ID = 7;
    private final static int VIEW_DETAILS_ID = 8;
    private final static int FULL_APP_LIST_ID = 9;
    private final static int TEST_NETWORK_ID = 10;
    private final static int GAMESTREAM_EOL_ID = 11;

    // Whether this activity was created with the compact layout
    private boolean compactUi;

    private void initializeViews() {
        setContentView(R.layout.activity_pc_view);

        UiHelper.notifyNewRootView(this);

        // Allow floating expanded PiP overlays while browsing PCs
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            setShouldDockBigOverlays(false);
        }

        // Set default preferences if we've never been run
        StreamSettings.setDefaultValues(this);

        // Set the correct layout for the PC grid
        pcGridAdapter.updateLayoutWithPreferences(this, PreferenceConfiguration.readPreferences(this));
        if (appView != null) {
            appView.updateLayoutWithPreferences();
        }

        // Setup the list view
        ImageButton settingsButton = findViewById(R.id.settingsButton);
        ImageButton addComputerButton = findViewById(R.id.manuallyAddPc);

        settingsButton.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(PcView.this, StreamSettings.class));
            }
        });
        addComputerButton.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent i = new Intent(PcView.this, AddComputerManually.class);
                startActivity(i);
            }
        });
        ImageButton appGridSizeToggleButton = findViewById(R.id.appGridSizeToggleButton);
        appGridSizeToggleButton.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                cycleAppGridMode();
            }
        });
        updateTopBarForAppList();

        getFragmentManager().beginTransaction()
            .replace(R.id.pcFragmentContainer, new AdapterFragment())
            .commitAllowingStateLoss();

        // Initialize Quick Launch component
        LinearLayout quickLaunchSection = findViewById(R.id.quickLaunchSection);
        LinearLayout quickLaunchContainer = findViewById(R.id.quickLaunchContainer);
        quickLaunchView = new QuickLaunchView(this, quickLaunchSection, quickLaunchContainer, this);
        if (appView != null) {
            quickLaunchView.setComputerFilter(appView.getComputerUuid());
        }

        // Initialize Overrides section
        overridesView = new OverridesView(this);
        overridesView.setShownOverridesListener(new Runnable() {
            @Override
            public void run() {
                if (appView != null) {
                    appView.onShownOverridesChanged();
                }
            }
        });

        // Setup overrides toggle button
        ImageView overridesToggleButton = findViewById(R.id.overridesToggleButton);
        if (overridesToggleButton != null && overridesView != null) {
            overridesView.setupToggleButton(overridesToggleButton);
        }

        // Setup auto-resume toggle button
        ImageButton autoResumeToggleButton = findViewById(R.id.autoResumeToggleButton);
        if (autoResumeToggleButton != null) {
            updateAutoResumeButtonIcon(autoResumeToggleButton);
            autoResumeToggleButton.setOnClickListener(v -> {
                SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(this);
                boolean current = prefs.getBoolean("checkbox_auto_resume_stream", false);
                boolean newValue = !current;
                prefs.edit().putBoolean("checkbox_auto_resume_stream", newValue).apply();
                updateAutoResumeButtonIcon(autoResumeToggleButton);
                String label = newValue ? "ON" : "OFF";
                Toast.makeText(this, Html.fromHtml("Auto-resume stream <b>" + label + "</b>", Html.FROM_HTML_MODE_LEGACY), Toast.LENGTH_SHORT).show();
            });
        }

        noPcFoundLayout = findViewById(R.id.no_pc_found_layout);
        // The screen continues behind the navigation bar, so center this in the part above it
        UiHelper.applyStatusBarPadding(noPcFoundLayout);
        updateNoPcFoundLayout();
        pcGridAdapter.notifyDataSetChanged();
    }

    private void updateNoPcFoundLayout() {
        if (appView == null && pcGridAdapter.getCount() == 0) {
            noPcFoundLayout.setVisibility(View.VISIBLE);
        }
        else {
            noPcFoundLayout.setVisibility(View.INVISIBLE);
        }
    }

    // While an app list is shown, the add PC button becomes the app view toggle
    private void updateTopBarForAppList() {
        ImageButton addComputerButton = findViewById(R.id.manuallyAddPc);
        ImageButton appGridSizeToggleButton = findViewById(R.id.appGridSizeToggleButton);

        if (appView != null) {
            addComputerButton.setVisibility(View.GONE);
            appGridSizeToggleButton.setVisibility(View.VISIBLE);

            // The icon shows the view the button switches to
            switch (getNextAppGridMode()) {
                case PreferenceConfiguration.APP_GRID_MODE_COMPACT:
                    appGridSizeToggleButton.setImageResource(R.drawable.ic_app_grid_compact);
                    break;
                case PreferenceConfiguration.APP_GRID_MODE_CARDS:
                    appGridSizeToggleButton.setImageResource(R.drawable.ic_app_grid_cards);
                    break;
                default:
                    appGridSizeToggleButton.setImageResource(R.drawable.ic_app_grid_large);
                    break;
            }
        }
        else {
            addComputerButton.setVisibility(View.VISIBLE);
            appGridSizeToggleButton.setVisibility(View.GONE);
        }
    }

    private int getNextAppGridMode() {
        int mode = PreferenceConfiguration.readPreferences(this).appGridMode;
        return (mode + 1) % PreferenceConfiguration.APP_GRID_MODE_COUNT;
    }

    private void cycleAppGridMode() {
        if (appView == null) {
            return;
        }

        PreferenceManager.getDefaultSharedPreferences(this)
                .edit()
                .putInt(PreferenceConfiguration.APP_GRID_MODE_PREF_STRING, getNextAppGridMode())
                .apply();

        // Re-create the grid to pick up the new item and column sizes
        appView.updateLayoutWithPreferences();
        replaceGridFragment();
        updateTopBarForAppList();
    }

    private void replaceGridFragment() {
        // The fragment asks us which grid to show, so this swaps
        // between the PC grid and the app grid. It runs now rather than on a later pass, so
        // the new grid is in place in the same layout as the Quick Launch section showing or
        // hiding for it, and the old grid is never seen moving.
        try {
            getFragmentManager().beginTransaction()
                    .replace(R.id.pcFragmentContainer, new AdapterFragment())
                    .commitAllowingStateLoss();
            getFragmentManager().executePendingTransactions();
        } catch (IllegalStateException e) {
            e.printStackTrace();
        }
    }

    private void showAppList(ComputerDetails computer, boolean newlyPaired, boolean showHiddenApps) {
        if (appView != null) {
            appView.close();
        }

        appView = new AppView(this, this, managerBinder, computer, newlyPaired, showHiddenApps);
        PreferenceConfiguration.setLastPcUuid(this, computer.uuid);

        setTitle(computer.name);
        if (quickLaunchView != null) {
            quickLaunchView.setComputerFilter(computer.uuid);
        }
        updateTopBarForAppList();
        updateNoPcFoundLayout();
        replaceGridFragment();

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && appListBackCallback == null) {
            appListBackCallback = new OnBackInvokedCallback() {
                @Override
                public void onBackInvoked() {
                    closeAppList();
                }
            };
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT, appListBackCallback);
        }

        // If polling is already running, the app list needs its own poller now.
        // Otherwise startComputerUpdates() will start it.
        if (runningPolling) {
            appView.startPolling();
        }
    }

    @Override
    public void closeAppList() {
        if (appView == null) {
            return;
        }

        appView.close();
        appView = null;

        unregisterAppListBackCallback();

        setTitle(pcListTitle);
        if (quickLaunchView != null) {
            quickLaunchView.setComputerFilter(null);
        }
        updateTopBarForAppList();
        updateNoPcFoundLayout();
        replaceGridFragment();
    }

    private void unregisterAppListBackCallback() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && appListBackCallback != null) {
            getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(appListBackCallback);
            appListBackCallback = null;
        }
    }

    @Override
    // NOTE: This will NOT be called on Android 13+ with android:enableOnBackInvokedCallback="true"
    public void onBackPressed() {
        // Back from the app list returns to the PC list
        if (appView != null) {
            closeAppList();
        }
        else {
            super.onBackPressed();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);

        if (requestCode == AppView.REQUEST_APP_SETTINGS && appView != null) {
            appView.onAppSettingsResult();
        }
    }

    // Counts the app's started activities to see when it comes to the foreground
    private static void registerForegroundTracker(Application application) {
        if (foregroundTrackerRegistered) {
            return;
        }
        foregroundTrackerRegistered = true;

        application.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            private int startedActivities;
            private boolean changingConfigurations;

            @Override
            public void onActivityStarted(Activity activity) {
                if (changingConfigurations) {
                    // The same activity made again, so it was never stopped as far as we count
                    changingConfigurations = false;
                    return;
                }
                if (startedActivities++ == 0) {
                    showRefreshRateOnResume = activity instanceof PcView;
                }
            }

            @Override
            public void onActivityStopped(Activity activity) {
                if (activity.isChangingConfigurations()) {
                    changingConfigurations = true;
                    return;
                }
                // Not below 0 if an activity started before we were registered
                startedActivities = Math.max(0, startedActivities - 1);
            }

            @Override
            public void onActivityCreated(Activity activity, Bundle savedInstanceState) {}
            @Override
            public void onActivityResumed(Activity activity) {}
            @Override
            public void onActivityPaused(Activity activity) {}
            @Override
            public void onActivitySaveInstanceState(Activity activity, Bundle outState) {}
            @Override
            public void onActivityDestroyed(Activity activity) {}
        });
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        compactUi = UiHelper.applyCompactTheme(this);

        // Traces of sessions that ended while they couldn't be sent
        com.limelight.utils.SessionTrace.uploadPending(this);

        if (savedInstanceState != null) {
            initialAppListUuid = savedInstanceState.getString(APP_LIST_UUID_STATE);
        }
        else {
            initialAppListUuid = PreferenceConfiguration.getPcUuidToOpen(this);
        }

        // Before onStart(), so this activity starting is counted
        registerForegroundTracker(getApplication());

        // Assume we're in the foreground when created to avoid a race
        // between binding to CMS and onResume()
        inForeground = true;

        pcListTitle = getTitle();

        // Create a GLSurfaceView to fetch GLRenderer unless we have
        // a cached result already.
        final GlPreferences glPrefs = GlPreferences.readPreferences(this);
        if (!glPrefs.savedFingerprint.equals(Build.FINGERPRINT) || glPrefs.glRenderer.isEmpty()) {
            GLSurfaceView surfaceView = new GLSurfaceView(this);
            surfaceView.setRenderer(new GLSurfaceView.Renderer() {
                @Override
                public void onSurfaceCreated(GL10 gl10, EGLConfig eglConfig) {
                    // Save the GLRenderer string so we don't need to do this next time
                    glPrefs.glRenderer = gl10.glGetString(GL10.GL_RENDERER);
                    glPrefs.savedFingerprint = Build.FINGERPRINT;
                    glPrefs.writePreferences();

                    LimeLog.info("Fetched GL Renderer: " + glPrefs.glRenderer);

                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            completeOnCreate();
                        }
                    });
                }

                @Override
                public void onSurfaceChanged(GL10 gl10, int i, int i1) {
                }

                @Override
                public void onDrawFrame(GL10 gl10) {
                }
            });
            setContentView(surfaceView);
        }
        else {
            LimeLog.info("Cached GL Renderer: " + glPrefs.glRenderer);
            completeOnCreate();
        }
    }

    private void completeOnCreate() {
        completeOnCreateCalled = true;

        shortcutHelper = new ShortcutHelper(this);

        UiHelper.setLocale(this);

        // Bind to the computer manager service
        bindService(new Intent(PcView.this, ComputerManagerService.class), serviceConnection,
                Service.BIND_AUTO_CREATE);

        pcGridAdapter = new PcGridAdapter(this, PreferenceConfiguration.readPreferences(this));

        initializeViews();
    }

    private void updateAutoResumeButtonIcon(ImageButton button) {
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(this);
        boolean enabled = prefs.getBoolean("checkbox_auto_resume_stream", false);
        button.setImageResource(enabled ? R.drawable.ic_auto_resume_enabled : R.drawable.ic_auto_resume);
    }

    private void startComputerUpdates() {
        // Only allow polling to start if we're bound to CMS, polling is not already running,
        // and our activity is in the foreground.
        if (managerBinder != null && !runningPolling && inForeground) {
            freezeUpdates = false;
            managerBinder.startPolling(new ComputerManagerListener() {
                @Override
                public void notifyComputerUpdated(final ComputerDetails details, final boolean isFreshPoll) {
                    if (!freezeUpdates) {
                        PcView.this.runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                updateComputer(details, isFreshPoll);
                            }
                        });

                        // Add a launcher shortcut for this PC (off the main thread to prevent ANRs)
                        if (details.pairState == PairState.PAIRED) {
                            shortcutHelper.createAppViewShortcutForOnlineHost(details);
                        }

                        AppView currentAppView = appView;
                        if (currentAppView != null) {
                            currentAppView.onComputerUpdated(details);
                        }
                    }
                }
            });

            AppView currentAppView = appView;
            if (currentAppView != null) {
                currentAppView.startPolling();
            }

            runningPolling = true;
        }
    }

    private void stopComputerUpdates(boolean wait) {
        if (managerBinder != null) {
            if (!runningPolling) {
                return;
            }

            freezeUpdates = true;

            AppView currentAppView = appView;
            if (currentAppView != null) {
                currentAppView.stopPolling();
            }

            managerBinder.stopPolling();

            if (wait) {
                managerBinder.waitForPollingStopped();
            }

            runningPolling = false;
        }
    }

    @Override
    public void onDestroy() {
        super.onDestroy();

        // Notify QuickLaunchView of destroy
        if (quickLaunchView != null) {
            quickLaunchView.onDestroy();
        }

        // Notify OverridesView of destroy
        if (overridesView != null) {
            overridesView.onDestroy();
        }

        if (appView != null) {
            appView.close();
            appView = null;
        }
        unregisterAppListBackCallback();

        SpinnerDialog.closeDialogs(this);

        if (managerBinder != null) {
            unbindService(serviceConnection);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();

        // The compact layout setting changes the theme, which needs a new activity
        if (UiHelper.isCompactUi(this) != compactUi) {
            recreate();
            return;
        }

        // Display a decoder crash notification if we've returned after a crash
        UiHelper.showDecoderCrashDialog(this);

        // Display current refresh rate when the app comes to the foreground here
        if (showRefreshRateOnResume) {
            Display display = getWindowManager().getDefaultDisplay();
            float refreshRate = display.getRefreshRate();
            Toast.makeText(this, Html.fromHtml("Current refresh rate: <b>" + UiHelper.formatRefreshRate(refreshRate) + "</b>"), Toast.LENGTH_LONG).show();
            showRefreshRateOnResume = false;
        }

        inForeground = true;
        startComputerUpdates();

        // Sync auto-resume button in case preference changed in Settings
        ImageButton autoResumeBtn = findViewById(R.id.autoResumeToggleButton);
        if (autoResumeBtn != null) {
            updateAutoResumeButtonIcon(autoResumeBtn);
        }

        // Notify QuickLaunchView of resume
        if (quickLaunchView != null) {
            quickLaunchView.onResume();
        }

        // Notify OverridesView of resume
        if (overridesView != null) {
            overridesView.onResume();
        }

        UpdateChecker.onMainScreenResumed(this);
    }

    @Override
    protected void onPause() {
        super.onPause();

        inForeground = false;
        stopComputerUpdates(false);
        UpdateChecker.onMainScreenPaused();

        // Notify QuickLaunchView of pause
        if (quickLaunchView != null) {
            quickLaunchView.onPause();
        }

        // Notify OverridesView of pause
        if (overridesView != null) {
            overridesView.onPause();
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);

        // Keep the app list across the activity being made again, like by a configuration
        // change we don't handle or being destroyed in the background during a stream
        AppView currentAppView = appView;
        if (currentAppView != null) {
            outState.putString(APP_LIST_UUID_STATE, currentAppView.getComputerUuid());
        }
        else if (initialAppListUuid != null) {
            // Made again before the service bound, so the app list wasn't opened yet
            outState.putString(APP_LIST_UUID_STATE, initialAppListUuid);
        }
    }

    @Override
    protected void onStop() {
        super.onStop();

        Dialog.closeDialogs(this);
    }

    @Override
    public void onCreateContextMenu(ContextMenu menu, View v, ContextMenuInfo menuInfo) {
        // Handle Quick Launch button context menu
        if (quickLaunchView != null && quickLaunchView.onCreateContextMenu(menu, v, menuInfo)) {
            return;
        }

        if (appView != null) {
            super.onCreateContextMenu(menu, v, menuInfo);
            appView.onCreateContextMenu(menu, v, menuInfo);
            return;
        }

        stopComputerUpdates(false);

        // Call superclass
        super.onCreateContextMenu(menu, v, menuInfo);
                
        AdapterContextMenuInfo info = (AdapterContextMenuInfo) menuInfo;
        ComputerObject computer = (ComputerObject) pcGridAdapter.getItem(info.position);

        // Add a header with PC status details
        menu.clearHeader();
        String headerTitle = computer.details.name + " - ";
        switch (computer.details.state)
        {
            case ONLINE:
                headerTitle += getResources().getString(R.string.pcview_menu_header_online);
                break;
            case OFFLINE:
                menu.setHeaderIcon(R.drawable.ic_pc_offline);
                headerTitle += getResources().getString(R.string.pcview_menu_header_offline);
                break;
            case UNKNOWN:
                headerTitle += getResources().getString(R.string.pcview_menu_header_unknown);
                break;
        }

        menu.setHeaderTitle(headerTitle);

        // Inflate the context menu
        if (computer.details.state == ComputerDetails.State.OFFLINE ||
            computer.details.state == ComputerDetails.State.UNKNOWN) {
            menu.add(Menu.NONE, WOL_ID, 1, getResources().getString(R.string.pcview_menu_send_wol));
            menu.add(Menu.NONE, GAMESTREAM_EOL_ID, 2, getResources().getString(R.string.pcview_menu_eol));
        }
        else if (computer.details.pairState != PairState.PAIRED) {
            menu.add(Menu.NONE, PAIR_ID, 1, getResources().getString(R.string.pcview_menu_pair_pc));
            if (computer.details.nvidiaServer) {
                menu.add(Menu.NONE, GAMESTREAM_EOL_ID, 2, getResources().getString(R.string.pcview_menu_eol));
            }
        }
        else {
            if (computer.details.runningGameId != 0) {
                menu.add(Menu.NONE, RESUME_ID, 1, getResources().getString(R.string.applist_menu_resume));
                menu.add(Menu.NONE, QUIT_ID, 2, getResources().getString(R.string.applist_menu_quit));
            }

            if (computer.details.nvidiaServer) {
                menu.add(Menu.NONE, GAMESTREAM_EOL_ID, 3, getResources().getString(R.string.pcview_menu_eol));
            }

            menu.add(Menu.NONE, FULL_APP_LIST_ID, 4, getResources().getString(R.string.pcview_menu_app_list));
        }

        menu.add(Menu.NONE, TEST_NETWORK_ID, 5, getResources().getString(R.string.pcview_menu_test_network));
        menu.add(Menu.NONE, DELETE_ID, 6, getResources().getString(R.string.pcview_menu_delete_pc));
        menu.add(Menu.NONE, VIEW_DETAILS_ID, 7,  getResources().getString(R.string.pcview_menu_details));
    }

    @Override
    public void onContextMenuClosed(Menu menu) {
        // For some reason, this gets called again _after_ onPause() is called on this activity.
        // startComputerUpdates() manages this and won't actual start polling until the activity
        // returns to the foreground.
        startComputerUpdates();
    }

    // The name set in Android's settings (Settings.Global.DEVICE_NAME, public from Android 7.1
    // but stored under the same key on many older devices), else the model
    private String getPairingDeviceName() {
        try {
            String name = android.provider.Settings.Global.getString(getContentResolver(), "device_name");
            if (name != null && !name.trim().isEmpty()) {
                return name;
            }
        } catch (Exception ignored) {}
        return Build.MODEL;
    }

    private void doPair(final ComputerDetails computer) {
        if (computer.state == ComputerDetails.State.OFFLINE || computer.activeAddress == null) {
            Toast.makeText(PcView.this, getResources().getString(R.string.pair_pc_offline), Toast.LENGTH_SHORT).show();
            return;
        }
        if (managerBinder == null) {
            Toast.makeText(PcView.this, getResources().getString(R.string.error_manager_not_running), Toast.LENGTH_LONG).show();
            return;
        }

        Toast.makeText(PcView.this, getResources().getString(R.string.pairing), Toast.LENGTH_SHORT).show();
        new Thread(new Runnable() {
            @Override
            public void run() {
                NvHTTP httpConn;
                String message;
                boolean success = false;
                try {
                    // Stop updates and wait while pairing
                    stopComputerUpdates(true);

                    httpConn = new NvHTTP(ServerHelper.getCurrentAddressFromComputer(computer),
                            computer.httpsPort, managerBinder.getUniqueId(), computer.serverCert,
                            PlatformBinding.getCryptoProvider(PcView.this));
                    if (httpConn.getPairState() == PairState.PAIRED) {
                        // Don't display any toast, but open the app list
                        message = null;
                        success = true;
                    }
                    else {
                        final String pinStr = PairingManager.generatePinString();

                        // Spin the dialog off in a thread because it blocks
                        Dialog.displayDialog(PcView.this, getResources().getString(R.string.pair_pairing_title),
                                getResources().getString(R.string.pair_pairing_msg)+" "+pinStr+"\n\n"+
                                getResources().getString(R.string.pair_pairing_help), false);

                        httpConn.setDeviceName(getPairingDeviceName());
                        PairingManager pm = httpConn.getPairingManager();

                        PairState pairState = pm.pair(httpConn.getServerInfo(true), pinStr);
                        if (pairState == PairState.PIN_WRONG) {
                            message = getResources().getString(R.string.pair_incorrect_pin);
                        }
                        else if (pairState == PairState.FAILED) {
                            if (computer.runningGameId != 0) {
                                message = getResources().getString(R.string.pair_pc_ingame);
                            }
                            else {
                                message = getResources().getString(R.string.pair_fail);
                            }
                        }
                        else if (pairState == PairState.ALREADY_IN_PROGRESS) {
                            message = getResources().getString(R.string.pair_already_in_progress);
                        }
                        else if (pairState == PairState.PAIRED) {
                            // Just navigate to the app view without displaying a toast
                            message = null;
                            success = true;

                            // Pin this certificate for later HTTPS use
                            managerBinder.getComputer(computer.uuid).serverCert = pm.getPairedCert();

                            // Invalidate reachability information after pairing to force
                            // a refresh before reading pair state again
                            managerBinder.invalidateStateForComputer(computer.uuid);
                        }
                        else {
                            // Should be no other values
                            message = null;
                        }
                    }
                } catch (UnknownHostException e) {
                    message = getResources().getString(R.string.error_unknown_host);
                } catch (FileNotFoundException e) {
                    message = getResources().getString(R.string.error_404);
                } catch (XmlPullParserException | IOException e) {
                    e.printStackTrace();
                    message = e.getMessage();
                }

                Dialog.closeDialogs(PcView.this);

                final String toastMessage = message;
                final boolean toastSuccess = success;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (toastMessage != null) {
                            Toast.makeText(PcView.this, toastMessage, Toast.LENGTH_LONG).show();
                        }

                        if (toastSuccess) {
                            // Open the app list after a successful pairing attempt
                            doAppList(computer, true, false);
                        }

                        // Start polling again if we're still in the foreground
                        startComputerUpdates();
                    }
                });
            }
        }).start();
    }

    private void doWakeOnLan(final ComputerDetails computer) {
        if (computer.state == ComputerDetails.State.ONLINE) {
            Toast.makeText(PcView.this, getResources().getString(R.string.wol_pc_online), Toast.LENGTH_SHORT).show();
            return;
        }

        if (computer.macAddress == null) {
            Toast.makeText(PcView.this, getResources().getString(R.string.wol_no_mac), Toast.LENGTH_SHORT).show();
            return;
        }

        new Thread(new Runnable() {
            @Override
            public void run() {
                String message;
                try {
                    WakeOnLanSender.sendWolPacket(computer);
                    message = getResources().getString(R.string.wol_waking_msg);
                } catch (IOException e) {
                    message = getResources().getString(R.string.wol_fail);
                }

                final String toastMessage = message;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        Toast.makeText(PcView.this, toastMessage, Toast.LENGTH_LONG).show();
                    }
                });
            }
        }).start();
    }

    private void doUnpair(final ComputerDetails computer) {
        if (computer.state == ComputerDetails.State.OFFLINE || computer.activeAddress == null) {
            Toast.makeText(PcView.this, getResources().getString(R.string.error_pc_offline), Toast.LENGTH_SHORT).show();
            return;
        }
        if (managerBinder == null) {
            Toast.makeText(PcView.this, getResources().getString(R.string.error_manager_not_running), Toast.LENGTH_LONG).show();
            return;
        }

        Toast.makeText(PcView.this, getResources().getString(R.string.unpairing), Toast.LENGTH_SHORT).show();
        new Thread(new Runnable() {
            @Override
            public void run() {
                NvHTTP httpConn;
                String message;
                try {
                    httpConn = new NvHTTP(ServerHelper.getCurrentAddressFromComputer(computer),
                            computer.httpsPort, managerBinder.getUniqueId(), computer.serverCert,
                            PlatformBinding.getCryptoProvider(PcView.this));
                    if (httpConn.getPairState() == PairingManager.PairState.PAIRED) {
                        httpConn.unpair();
                        if (httpConn.getPairState() == PairingManager.PairState.NOT_PAIRED) {
                            message = getResources().getString(R.string.unpair_success);
                        }
                        else {
                            message = getResources().getString(R.string.unpair_fail);
                        }
                    }
                    else {
                        message = getResources().getString(R.string.unpair_error);
                    }
                } catch (UnknownHostException e) {
                    message = getResources().getString(R.string.error_unknown_host);
                } catch (FileNotFoundException e) {
                    message = getResources().getString(R.string.error_404);
                } catch (XmlPullParserException | IOException e) {
                    message = e.getMessage();
                    e.printStackTrace();
                }

                final String toastMessage = message;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        Toast.makeText(PcView.this, toastMessage, Toast.LENGTH_LONG).show();
                    }
                });
            }
        }).start();
    }

    private void doAppList(ComputerDetails computer, boolean newlyPaired, boolean showHiddenGames) {
        if (computer.state == ComputerDetails.State.OFFLINE) {
            Toast.makeText(PcView.this, getResources().getString(R.string.error_pc_offline), Toast.LENGTH_SHORT).show();
            return;
        }
        if (managerBinder == null) {
            Toast.makeText(PcView.this, getResources().getString(R.string.error_manager_not_running), Toast.LENGTH_LONG).show();
            return;
        }

        // Use the service's copy of the PC, which polling keeps up to date
        ComputerDetails liveComputer = managerBinder.getComputer(computer.uuid);
        if (liveComputer == null) {
            return;
        }

        showAppList(liveComputer, newlyPaired, showHiddenGames);
    }

    @Override
    public boolean onContextItemSelected(MenuItem item) {
        // Handle Quick Launch context menu items
        if (quickLaunchView != null && quickLaunchView.onContextItemSelected(item)) {
            return true;
        }

        if (appView != null) {
            return appView.onContextItemSelected(item) || super.onContextItemSelected(item);
        }

        AdapterContextMenuInfo info = (AdapterContextMenuInfo) item.getMenuInfo();
        final ComputerObject computer = (ComputerObject) pcGridAdapter.getItem(info.position);
        switch (item.getItemId()) {
            case PAIR_ID:
                doPair(computer.details);
                return true;

            case UNPAIR_ID:
                doUnpair(computer.details);
                return true;

            case WOL_ID:
                doWakeOnLan(computer.details);
                return true;

            case DELETE_ID:
                if (ActivityManager.isUserAMonkey()) {
                    LimeLog.info("Ignoring delete PC request from monkey");
                    return true;
                }
                UiHelper.displayDeletePcConfirmationDialog(this, computer.details, new Runnable() {
                    @Override
                    public void run() {
                        if (managerBinder == null) {
                            Toast.makeText(PcView.this, getResources().getString(R.string.error_manager_not_running), Toast.LENGTH_LONG).show();
                            return;
                        }
                        removeComputer(computer.details);
                    }
                }, null);
                return true;

            case FULL_APP_LIST_ID:
                doAppList(computer.details, false, true);
                return true;

            case RESUME_ID:
                if (managerBinder == null) {
                    Toast.makeText(PcView.this, getResources().getString(R.string.error_manager_not_running), Toast.LENGTH_LONG).show();
                    return true;
                }

                ServerHelper.doStart(this, new NvApp("app", computer.details.runningGameId, false), computer.details, managerBinder);
                return true;

            case QUIT_ID:
                if (managerBinder == null) {
                    Toast.makeText(PcView.this, getResources().getString(R.string.error_manager_not_running), Toast.LENGTH_LONG).show();
                    return true;
                }

                // Display a confirmation dialog first
                UiHelper.displayQuitConfirmationDialog(this, new Runnable() {
                    @Override
                    public void run() {
                        ServerHelper.doQuit(PcView.this, computer.details,
                                new NvApp("app", 0, false), managerBinder, null);
                    }
                }, null);
                return true;

            case VIEW_DETAILS_ID:
                Dialog.displayDialog(PcView.this, getResources().getString(R.string.title_details), computer.details.toString(), false);
                return true;

            case TEST_NETWORK_ID:
                ServerHelper.doNetworkTest(PcView.this);
                return true;

            case GAMESTREAM_EOL_ID:
                HelpLauncher.launchGameStreamEolFaq(PcView.this);
                return true;

            default:
                return super.onContextItemSelected(item);
        }
    }
    
    private void removeComputer(ComputerDetails details) {
        managerBinder.removeComputer(details);

        new DiskAssetLoader(this).deleteAssetsForComputer(details.uuid);

        // Delete hidden games preference value
        getSharedPreferences(AppView.HIDDEN_APPS_PREF_FILENAME, MODE_PRIVATE)
                .edit()
                .remove(details.uuid)
                .apply();

        for (int i = 0; i < pcGridAdapter.getCount(); i++) {
            ComputerObject computer = (ComputerObject) pcGridAdapter.getItem(i);

            if (details.equals(computer.details)) {
                // Disable or delete shortcuts referencing this PC
                shortcutHelper.disableComputerShortcut(details,
                        getResources().getString(R.string.scut_deleted_pc));

                pcGridAdapter.removeComputer(computer);
                pcGridAdapter.notifyDataSetChanged();

                if (pcGridAdapter.getCount() == 0) {
                    // Show the "Discovery in progress" view
                    noPcFoundLayout.setVisibility(View.VISIBLE);
                }

                break;
            }
        }
    }
    
    private void updateComputer(ComputerDetails details, boolean isFreshPoll) {
        ComputerObject existingEntry = null;

        for (int i = 0; i < pcGridAdapter.getCount(); i++) {
            ComputerObject computer = (ComputerObject) pcGridAdapter.getItem(i);

            // Check if this is the same computer
            if (details.uuid.equals(computer.details.uuid)) {
                existingEntry = computer;
                break;
            }
        }

        if (existingEntry != null) {
            // Replace the information in the existing entry
            existingEntry.details = details;
        }
        else {
            // Add a new entry
            pcGridAdapter.addComputer(new ComputerObject(details));

            // Remove the "Discovery in progress" view
            noPcFoundLayout.setVisibility(View.INVISIBLE);
        }

        // Notify the view that the data has changed
        pcGridAdapter.notifyDataSetChanged();
        
        // Update Quick Launch running status
        if (quickLaunchView != null) {
            quickLaunchView.updateRunningStatus(details.runningGameId, details.uuid);
        }

        // Check for a session to resume after device sleep — only when PcView is fully visible
        // and the update reflects a real network poll, not the initial stale cache dispatch.
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        if (isFreshPoll && pm.isInteractive() && inForeground && SessionResumeManager.hasPendingSession(this)) {
            String pendingUuid = SessionResumeManager.getPendingPcUuid(this);
            int pendingAppId = SessionResumeManager.getPendingAppId(this);
            android.util.Log.d("SessionResume", "updateComputer: pending uuid=" + pendingUuid
                    + " appId=" + pendingAppId
                    + " | computer uuid=" + details.uuid
                    + " runningGameId=" + details.runningGameId
                    + " state=" + details.state);
            if (details.uuid.equals(pendingUuid)) {
                if (details.runningGameId == pendingAppId) {
                    autoResumeNoGamePollCount = 0;
                    android.util.Log.d("SessionResume", "Match — launching resume");
                    startActivity(SessionResumeManager.buildResumeIntent(this));
                    SessionResumeManager.clear(this);
                } else if (details.runningGameId != 0) {
                    autoResumeNoGamePollCount = 0;
                    android.util.Log.d("SessionResume", "Different app running — discarding");
                    SessionResumeManager.clear(this);
                } else if (details.state != ComputerDetails.State.OFFLINE) {
                    autoResumeNoGamePollCount++;
                    android.util.Log.d("SessionResume", "runningGameId=0, online — waiting (poll " + autoResumeNoGamePollCount + "/3)");
                    if (autoResumeNoGamePollCount >= 3) {
                        autoResumeNoGamePollCount = 0;
                        android.util.Log.d("SessionResume", "No game after 3 polls — discarding");
                        SessionResumeManager.clear(this);
                    }
                } else {
                    android.util.Log.d("SessionResume", "Computer offline — waiting for next poll");
                }
            } else {
                android.util.Log.d("SessionResume", "UUID mismatch — not this computer");
            }
        }
    }

    @Override
    public int getAdapterFragmentLayoutId() {
        if (appView != null) {
            return appView.getAdapterFragmentLayoutId();
        }
        return R.layout.pc_grid_view;
    }

    @Override
    public void receiveAbsListView(AbsListView listView) {
        if (appView != null) {
            appView.receiveAbsListView(listView);
            return;
        }

        listView.setAdapter(pcGridAdapter);
        listView.setOnItemClickListener(new OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> arg0, View arg1, int pos,
                                    long id) {
                ComputerObject computer = (ComputerObject) pcGridAdapter.getItem(pos);
                if (computer.details.state == ComputerDetails.State.UNKNOWN ||
                    computer.details.state == ComputerDetails.State.OFFLINE) {
                    // Open the context menu if a PC is offline or refreshing
                    openContextMenu(arg1);
                } else if (computer.details.pairState != PairState.PAIRED) {
                    // Pair an unpaired machine by default
                    doPair(computer.details);
                } else {
                    doAppList(computer.details, false, false);
                }
            }
        });
        UiHelper.applyStatusBarPadding(listView);
        registerForContextMenu(listView);
    }
    
    // QuickLaunchCallback implementation
    @Override
    public ComputerManagerService.ComputerManagerBinder getManagerBinder() {
        return managerBinder;
    }

    public static class ComputerObject {
        public ComputerDetails details;

        public ComputerObject(ComputerDetails details) {
            if (details == null) {
                throw new IllegalArgumentException("details must not be null");
            }
            this.details = details;
        }

        @Override
        public String toString() {
            return details.name;
        }
    }
}
