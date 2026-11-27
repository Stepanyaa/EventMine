package ru.stepanyaa.eventmine.economy;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import ru.stepanyaa.eventmine.EventMinePlugin;

import java.lang.reflect.Method;
import java.util.UUID;

public final class EconomyManager {
    private final EventMinePlugin plugin;
    private Object vaultEconomy;
    private Class<?> vaultEconomyType;
    private Class<?> vaultResponseType;
    private Object playerPointsApi;
    private Class<?> playerPointsApiType;
    private volatile boolean vaultWarningLogged;
    private volatile boolean pointsWarningLogged;

    public EconomyManager(EventMinePlugin plugin) {
        this.plugin = plugin;
        refresh();
    }

    public void refresh() {
        vaultEconomy = null;
        vaultEconomyType = null;
        vaultResponseType = null;
        playerPointsApi = null;
        playerPointsApiType = null;
        vaultWarningLogged = false;
        pointsWarningLogged = false;
        try {
            org.bukkit.plugin.Plugin vaultPlugin = Bukkit.getPluginManager().getPlugin("Vault");
            if (vaultPlugin == null) throw new ClassNotFoundException("Vault plugin is not installed");
            ClassLoader vaultLoader = vaultPlugin.getClass().getClassLoader();
            vaultEconomyType = Class.forName("net.milkbowl.vault.economy.Economy", false, vaultLoader);
            ClassLoader apiLoader = org.bukkit.Bukkit.class.getClassLoader();
            Class<?> registeredType = Class.forName("org.bukkit.plugin.RegisteredServiceProvider", false, apiLoader);
            Class<?> servicesType = Class.forName("org.bukkit.plugin.ServicesManager", false, apiLoader);
            Object services = Bukkit.getServicesManager();
            Object registration = servicesType.getMethod("getRegistration", Class.class)
                    .invoke(services, vaultEconomyType);
            if (registration != null) {
                vaultEconomy = registeredType.getMethod("getProvider").invoke(registration);
                vaultResponseType = Class.forName("net.milkbowl.vault.economy.EconomyResponse", false, vaultLoader);
            }
        } catch (ReflectiveOperationException | LinkageError exception) {
            plugin.getLogger().fine("Vault economy API is not available: " + exception.getMessage());
        }

        if (Bukkit.getPluginManager().getPlugin("PlayerPoints") != null) {
            try {
                Object pointsPlugin = Bukkit.getPluginManager().getPlugin("PlayerPoints");
                playerPointsApi = pointsPlugin.getClass().getMethod("getAPI").invoke(pointsPlugin);
                playerPointsApiType = Class.forName("org.black_ixx.playerpoints.PlayerPointsAPI", false,
                        pointsPlugin.getClass().getClassLoader());
            } catch (ReflectiveOperationException | LinkageError exception) {
                playerPointsApi = null;
                playerPointsApiType = null;
                plugin.getLogger().warning("PlayerPoints is installed but its API could not be initialized: " + exception.getMessage());
            }
        }
    }

    public boolean hasVault() { return vaultEconomy != null; }
    public boolean hasPlayerPoints() { return playerPointsApi != null; }

    public boolean giveMoney(Player player, double amount) {
        if (amount <= 0.0) return false;
        if (vaultEconomy == null) {
            if (!vaultWarningLogged) {
                vaultWarningLogged = true;
                plugin.getLogger().warning("A money reward was configured, but no Vault economy provider is available. Money rewards are skipped.");
            }
            return false;
        }
        try {
            Method method = vaultEconomyType.getMethod("depositPlayer", OfflinePlayer.class, double.class);
            Object response = method.invoke(vaultEconomy, (OfflinePlayer) player, amount);
            if (response == null || vaultResponseType == null) return false;
            Object success = vaultResponseType.getField("transactionSuccess").get(response);
            return Boolean.TRUE.equals(success);
        } catch (ReflectiveOperationException | ClassCastException exception) {
            plugin.getLogger().warning("Could not deposit Vault money for " + player.getName() + ": " + exception.getMessage());
            return false;
        }
    }

    public boolean givePoints(Player player, int amount) {
        if (amount <= 0) return false;
        if (playerPointsApi == null) {
            if (!pointsWarningLogged) {
                pointsWarningLogged = true;
                plugin.getLogger().warning("A points reward was configured, but PlayerPoints is unavailable. Points rewards are skipped.");
            }
            return false;
        }
        try {
            Method method = playerPointsApiType.getMethod("give", UUID.class, int.class);
            Object result = method.invoke(playerPointsApi, player.getUniqueId(), amount);
            return !(result instanceof Boolean) || (Boolean) result;
        } catch (ReflectiveOperationException exception) {
            plugin.getLogger().warning("Could not give PlayerPoints to " + player.getName() + ": " + exception.getMessage());
            return false;
        }
    }
}
