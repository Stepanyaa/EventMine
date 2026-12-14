package ru.stepanyaa.eventmine;

import dev.faststats.Metrics;
import dev.faststats.bukkit.BukkitContext;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.java.JavaPlugin;
import ru.stepanyaa.eventmine.economy.EconomyManager;
import ru.stepanyaa.eventmine.eventapi.EventRegistry;
import ru.stepanyaa.eventmine.events.winter.FrozenMineHandler;
import ru.stepanyaa.eventmine.events.winter.IceVaultHandler;
import ru.stepanyaa.eventmine.season.SeasonManager;
import ru.stepanyaa.eventmine.events.AirDropHandler;
import ru.stepanyaa.eventmine.placeholder.EventMineExpansion;
import ru.stepanyaa.eventmine.platform.PlatformBridge;
import ru.stepanyaa.eventmine.platform.PlatformDetector;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class EventMinePlugin extends JavaPlugin {
    private static final String FASTSTATS_TOKEN = "db197cb431a3460391073b3c06836292";

    private final Map<String, RewardManager> rewardManagers = new ConcurrentHashMap<>();
    private ObsidianMineHandler obsidianHandler;
    private TreasureHuntHandler treasureHandler;
    private AirDropHandler airDropHandler;
    private FrozenMineHandler frozenMineHandler;
    private IceVaultHandler iceVaultHandler;
    private SeasonManager seasonManager;
    private final EventRegistry eventRegistry = new EventRegistry();
    private MessageManager messageManager;
    private PlatformBridge platform;
    private EconomyManager economyManager;
    private ModrinthUpdateChecker updateChecker;
    private BukkitContext fastStatsContext;

    @Override
    public void onEnable() {
        new DefaultFileUpdater(this).updateBundledFiles();
        reloadConfig();
        getConfig().options().copyDefaults(true);

        try {
            platform = PlatformDetector.detect(this);
        } catch (IllegalStateException exception) {
            getLogger().severe(exception.getMessage());
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        getLogger().info("Detected platform: " + platform.getName() + ", Minecraft " + PlatformDetector.minecraftVersion() + " (version whitelist disabled)");

        seasonManager = new SeasonManager(this);
        messageManager = new MessageManager(this);
        rewardManagers.put("obsidian", new RewardManager(this, "obsidian"));
        rewardManagers.put("treasure", new RewardManager(this, "treasure"));
        rewardManagers.put("airdrop", new RewardManager(this, "airdrop"));
        rewardManagers.put("frozen_mine", new RewardManager(this, "frozen_mine"));
        rewardManagers.put("ice_vault", new RewardManager(this, "ice_vault"));
        economyManager = new EconomyManager(this);
        obsidianHandler = new ObsidianMineHandler(this);
        treasureHandler = new TreasureHuntHandler(this);
        airDropHandler = new AirDropHandler(this);
        frozenMineHandler = new FrozenMineHandler(this);
        iceVaultHandler = new IceVaultHandler(this);

        eventRegistry.register(obsidianHandler);
        eventRegistry.register(treasureHandler);
        eventRegistry.register(airDropHandler);
        eventRegistry.register(frozenMineHandler);
        eventRegistry.register(iceVaultHandler);

        getServer().getPluginManager().registerEvents(obsidianHandler, this);
        getServer().getPluginManager().registerEvents(treasureHandler, this);
        getServer().getPluginManager().registerEvents(airDropHandler, this);
        getServer().getPluginManager().registerEvents(frozenMineHandler, this);
        getServer().getPluginManager().registerEvents(iceVaultHandler, this);
        getServer().getPluginManager().registerEvents(new RewardListener(this), this);

        EventMineCommand command = new EventMineCommand(this, obsidianHandler, treasureHandler, airDropHandler);
        if (getCommand("eventmine") != null) {
            getCommand("eventmine").setExecutor(command);
            getCommand("eventmine").setTabCompleter(command);
        }

        if (getServer().getPluginManager().getPlugin("PlaceholderAPI") != null) {
            if (!new EventMineExpansion(this).register()) {
                getLogger().warning("PlaceholderAPI was found, but EventMine placeholders could not be registered.");
            }
        }

        updateChecker = new ModrinthUpdateChecker(this);
        updateChecker.check();
        if (seasonManager.isSchedulerEnabled()) {
            seasonManager.start();
        } else {
            obsidianHandler.startRespawnTimer();
            if (getConfig().getBoolean("events.airdrop.enabled", true)) airDropHandler.startRespawnTimer();
        }

        startFastStats();
        getLogger().info("EventMine 3.0.0 has been enabled.");
    }

    private void startFastStats() {
        try {
            fastStatsContext = new BukkitContext.Factory(this, FASTSTATS_TOKEN)
                    .metrics(Metrics.Factory::create)
                    .create();
            fastStatsContext.ready();
            getLogger().info("FastStats metrics initialized.");
        } catch (LinkageError | RuntimeException exception) {
            fastStatsContext = null;
            getLogger().warning("FastStats could not be initialized: " + exception.getClass().getSimpleName()
                    + (exception.getMessage() == null ? "" : ": " + exception.getMessage()));
        }
    }

    @Override
    public void onDisable() {
        if (fastStatsContext != null) {
            try {
                fastStatsContext.shutdown();
            } catch (RuntimeException exception) {
                getLogger().warning("FastStats shutdown failed: " + exception.getMessage());
            }
            fastStatsContext = null;
        }

        if (seasonManager != null) seasonManager.stop();
        if (frozenMineHandler != null) frozenMineHandler.onDisable();
        if (iceVaultHandler != null) iceVaultHandler.onDisable();
        if (obsidianHandler != null) obsidianHandler.onDisable();
        if (treasureHandler != null) treasureHandler.onDisable();
        if (airDropHandler != null) airDropHandler.onDisable();
    }

    public ObsidianMineHandler getObsidianHandler() {
        return obsidianHandler;
    }

    public TreasureHuntHandler getTreasureHandler() {
        return treasureHandler;
    }

    public AirDropHandler getAirDropHandler() {
        return airDropHandler;
    }

    public FrozenMineHandler getFrozenMineHandler() { return frozenMineHandler; }

    public IceVaultHandler getIceVaultHandler() { return iceVaultHandler; }

    public SeasonManager getSeasonManager() { return seasonManager; }

    public EventRegistry getEventRegistry() { return eventRegistry; }

    public RewardManager getRewardManager() {
        return getRewardManager("treasure");
    }

    public RewardManager getRewardManager(String eventId) {
        RewardManager manager = rewardManagers.get(eventId.toLowerCase());
        if (manager == null) throw new IllegalArgumentException("Unknown event reward set: " + eventId);
        return manager;
    }

    public MessageManager getMessages() {
        return messageManager;
    }

    public PlatformBridge getPlatform() {
        return platform;
    }

    public EconomyManager getEconomyManager() {
        return economyManager;
    }

    public boolean hasAdminPermission(CommandSender sender) {
        return sender.hasPermission("eventmine.admin");
    }

    public void reloadPlugin() {
        Runnable reload = () -> {
            new DefaultFileUpdater(this).updateBundledFiles();
            if (seasonManager != null) seasonManager.stop();
            reloadConfig();
            getConfig().options().copyDefaults(true);
            saveConfig();
            messageManager.load();
            for (RewardManager manager : rewardManagers.values()) manager.reload();
            economyManager.refresh();
            obsidianHandler.manualReload();
            treasureHandler.manualReload();
            if (airDropHandler.isActive()) airDropHandler.manualRemove(getServer().getConsoleSender());
            if (frozenMineHandler != null) frozenMineHandler.onDisable();
            if (iceVaultHandler != null) iceVaultHandler.onDisable();
            seasonManager.restart();
            if (!seasonManager.isSchedulerEnabled()) {
                obsidianHandler.startRespawnTimer();
                if (getConfig().getBoolean("events.airdrop.enabled", true)) {
                    platform.runGlobalLater(airDropHandler::startRespawnTimer, 20L);
                }
            }
        };
        if (platform == null) reload.run();
        else platform.executeGlobal(reload);
    }
}
