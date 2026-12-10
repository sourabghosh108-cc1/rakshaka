package com.rakshaka.app.core;

import android.content.Context;

import com.rakshaka.app.ai.ModelAssetResolver;
import com.rakshaka.app.ai.RakshakaAiManager;
import com.rakshaka.app.bluetooth.BleEmergencyManager;
import com.rakshaka.app.bluetooth.BleTransport;
import com.rakshaka.app.communication.ChannelType;
import com.rakshaka.app.communication.CommunicationManager;
import com.rakshaka.app.communication.CommunicationOrchestrator;
import com.rakshaka.app.contacts.ContactRepository;
import com.rakshaka.app.contacts.SqliteContactRepository;
import com.rakshaka.app.emergency.EmergencyController;
import com.rakshaka.app.location.HardwareLocationManager;
import com.rakshaka.app.location.LocationProvider;
import com.rakshaka.app.mesh.MeshRelayEngine;
import com.rakshaka.app.mesh.MeshRelayManager;
import com.rakshaka.app.notifications.SmsChannel;
import com.rakshaka.app.notifications.SosNetworkBroadcaster;
import com.rakshaka.app.notifications.SosNotificationPoster;
import com.rakshaka.app.notifications.WhatsAppChannel;
import com.rakshaka.app.proximity.ProximityPolicyStore;
import com.rakshaka.app.security.PermissionAuditor;
import com.rakshaka.app.security.SecurityManager;
import com.rakshaka.app.storage.LocalEventStore;
import com.rakshaka.app.storage.RakshakaDatabaseHelper;
import com.rakshaka.app.telephony.EmergencyNumberDatabase;
import com.rakshaka.app.telephony.TelephonyEmergencyManager;
import com.rakshaka.app.voice.RakshakaVoiceManager;
import com.rakshaka.app.wifi.WifiDirectEmergencyManager;
import com.rakshaka.app.wifi.WifiDirectTransport;

/**
 * Explicit dependency wiring container for the entire integrated Rakshaka application.
 */
public final class ServiceContainer {
    private final AppExecutors executors;
    private final ModuleRegistry moduleRegistry;
    private final SecurityManager securityManager;
    private final PermissionAuditor permissionAuditor;
    private final RakshakaDatabaseHelper databaseHelper;
    private final LocalEventStore localEventStore;
    private final ProximityPolicyStore proximityPolicyStore;
    private final EmergencyNumberDatabase emergencyNumberDatabase;
    private final SqliteContactRepository contactRepository;
    private final HardwareLocationManager locationProvider;
    private final SosNotificationPoster notificationPoster;
    private final MeshRelayManager meshRelayEngine;
    private final BleEmergencyManager bleTransport;
    private final WifiDirectEmergencyManager wifiDirectTransport;
    private final SmsChannel smsChannel;
    private final WhatsAppChannel whatsAppChannel;
    private final SosNetworkBroadcaster networkBroadcaster;
    private final CommunicationOrchestrator communicationOrchestrator;
    private final ModelAssetResolver modelAssetResolver;
    private final RakshakaAiManager aiManager;
    private final RakshakaVoiceManager voiceManager;
    private final TelephonyEmergencyManager telephonyManager;
    private final EmergencyController emergencyController;

    public ServiceContainer(Context context) {
        Context appContext = context.getApplicationContext();
        this.executors = new AppExecutors();
        this.moduleRegistry = new ModuleRegistry();
        this.securityManager = new SecurityManager(appContext);
        String deviceId = securityManager.getOrCreateDeviceId();

        this.permissionAuditor = new PermissionAuditor(appContext);
        this.databaseHelper = new RakshakaDatabaseHelper(appContext);
        this.localEventStore = new LocalEventStore(databaseHelper);
        this.proximityPolicyStore = new ProximityPolicyStore(appContext);
        this.emergencyNumberDatabase = new EmergencyNumberDatabase(appContext, localEventStore, securityManager);
        this.contactRepository = new SqliteContactRepository(databaseHelper, securityManager);
        this.locationProvider = new HardwareLocationManager(appContext, executors);
        this.notificationPoster = new SosNotificationPoster(appContext);

        this.meshRelayEngine = new MeshRelayManager(
                deviceId, locationProvider, localEventStore, notificationPoster);
        this.bleTransport = new BleEmergencyManager(
                appContext, deviceId, meshRelayEngine, localEventStore, executors);
        this.wifiDirectTransport = new WifiDirectEmergencyManager(
                appContext, meshRelayEngine, localEventStore, executors);

        this.smsChannel = new SmsChannel(appContext);
        this.whatsAppChannel = new WhatsAppChannel(appContext, notificationPoster);
        this.networkBroadcaster = new SosNetworkBroadcaster(appContext);
        this.communicationOrchestrator = new CommunicationOrchestrator(
                localEventStore, contactRepository, executors);
        this.communicationOrchestrator.registerChannel(smsChannel);
        this.communicationOrchestrator.registerChannel(whatsAppChannel);
        this.communicationOrchestrator.registerChannel(networkBroadcaster);

        this.modelAssetResolver = new ModelAssetResolver(appContext);
        this.aiManager = new RakshakaAiManager(appContext, modelAssetResolver, localEventStore);
        this.voiceManager = new RakshakaVoiceManager(
                appContext, modelAssetResolver, aiManager, localEventStore, executors);
        this.telephonyManager = new TelephonyEmergencyManager(
                appContext, emergencyNumberDatabase, localEventStore);

        this.emergencyController = new EmergencyController(
                appContext,
                localEventStore,
                securityManager,
                locationProvider,
                proximityPolicyStore,
                emergencyNumberDatabase,
                bleTransport,
                wifiDirectTransport,
                meshRelayEngine,
                communicationOrchestrator,
                telephonyManager,
                voiceManager,
                executors
        );
    }

    public AppExecutors getExecutors() { return executors; }
    public ModuleRegistry getModuleRegistry() { return moduleRegistry; }
    public SecurityManager getSecurityManager() { return securityManager; }
    public PermissionAuditor getPermissionAuditor() { return permissionAuditor; }
    public LocalEventStore getLocalEventStore() { return localEventStore; }
    public ProximityPolicyStore getProximityPolicyStore() { return proximityPolicyStore; }
    public EmergencyNumberDatabase getEmergencyNumberDatabase() { return emergencyNumberDatabase; }
    public ContactRepository getContactRepository() { return contactRepository; }
    public LocationProvider getLocationProvider() { return locationProvider; }
    public MeshRelayEngine getMeshRelayEngine() { return meshRelayEngine; }
    public BleTransport getBleTransport() { return bleTransport; }
    public WifiDirectTransport getWifiDirectTransport() { return wifiDirectTransport; }
    public CommunicationManager getCommunicationManager() { return communicationOrchestrator; }
    public SosNetworkBroadcaster getNetworkBroadcaster() { return networkBroadcaster; }
    public ModelAssetResolver getModelAssetResolver() { return modelAssetResolver; }
    public RakshakaAiManager getAiManager() { return aiManager; }
    public RakshakaVoiceManager getVoiceManager() { return voiceManager; }
    public TelephonyEmergencyManager getTelephonyManager() { return telephonyManager; }
    public EmergencyController getEmergencyController() { return emergencyController; }
}
