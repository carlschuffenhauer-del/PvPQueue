package de.server.pvpqueue;

import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.io.BukkitObjectOutputStream;
import org.bukkit.util.io.BukkitObjectInputStream;

import java.io.*;
import java.util.*;

public final class PvPQueue extends JavaPlugin implements Listener, CommandExecutor {
    private final Deque<UUID> queue = new ArrayDeque<>();
    private final Map<UUID, UUID> opponents = new HashMap<>();
    private final Set<UUID> ending = new HashSet<>();
    private final Set<UUID> pendingRespawnRestore = new HashSet<>();
    private File dataFile;
    private YamlConfiguration data;

    @Override public void onEnable() {
        saveDefaultConfig();
        dataFile = new File(getDataFolder(), "playerdata.yml");
        data = YamlConfiguration.loadConfiguration(dataFile);
        Objects.requireNonNull(getCommand("pvp")).setExecutor(this);
        getServer().getPluginManager().registerEvents(this, this);
        getLogger().info("PvPQueue enabled.");
    }

    @Override public void onDisable() {
        // Keep backups on disk. Any player with a saved backup is restored on their next join.
        saveData();
    }

    private void saveData() {
        try { data.save(dataFile); } catch (IOException e) { getLogger().severe("Could not save playerdata.yml: " + e.getMessage()); }
    }

    private Location readLocation(String key) {
        String worldName = getConfig().getString(key + ".world");
        World world = worldName == null ? null : Bukkit.getWorld(worldName);
        if (world == null) return null;
        return new Location(world, getConfig().getDouble(key + ".x"), getConfig().getDouble(key + ".y"),
                getConfig().getDouble(key + ".z"), (float)getConfig().getDouble(key + ".yaw"),
                (float)getConfig().getDouble(key + ".pitch"));
    }

    private void setLocation(String key, Location loc) {
        getConfig().set(key + ".world", loc.getWorld().getName());
        getConfig().set(key + ".x", loc.getX()); getConfig().set(key + ".y", loc.getY());
        getConfig().set(key + ".z", loc.getZ()); getConfig().set(key + ".yaw", loc.getYaw());
        getConfig().set(key + ".pitch", loc.getPitch()); saveConfig();
    }

    private String encode(Object obj) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (BukkitObjectOutputStream out = new BukkitObjectOutputStream(bytes)) { out.writeObject(obj); }
        return Base64.getEncoder().encodeToString(bytes.toByteArray());
    }

    private Object decode(String value) throws IOException, ClassNotFoundException {
        byte[] bytes = Base64.getDecoder().decode(value);
        try (BukkitObjectInputStream in = new BukkitObjectInputStream(new ByteArrayInputStream(bytes))) { return in.readObject(); }
    }

    private void backup(Player p) {
        String id = p.getUniqueId().toString();
        try {
            Map<String, Object> snap = new HashMap<>();
            snap.put("contents", p.getInventory().getContents());
            snap.put("armor", p.getInventory().getArmorContents());
            snap.put("extra", p.getInventory().getExtraContents());
            snap.put("level", p.getLevel()); snap.put("exp", p.getExp());
            snap.put("health", p.getHealth()); snap.put("food", p.getFoodLevel());
            snap.put("saturation", p.getSaturation()); snap.put("gameMode", p.getGameMode().name());
            snap.put("locationWorld", p.getWorld().getName());
            snap.put("locationX", p.getLocation().getX()); snap.put("locationY", p.getLocation().getY());
            snap.put("locationZ", p.getLocation().getZ()); snap.put("yaw", p.getLocation().getYaw());
            snap.put("pitch", p.getLocation().getPitch());
            data.set("backups." + id, encode(snap));
            saveData();
        } catch (Exception e) {
            p.sendMessage("§cInventar-Sicherung fehlgeschlagen. Du wirst nicht in den Kampf geschickt.");
            getLogger().severe("Backup failed for " + p.getName() + ": " + e.getMessage());
            throw new IllegalStateException(e);
        }
    }

    @SuppressWarnings("unchecked")
    private void restore(Player p) {
        String id = p.getUniqueId().toString();
        String encoded = data.getString("backups." + id);
        if (encoded == null) return;
        try {
            Map<String, Object> s = (Map<String, Object>) decode(encoded);
            p.getInventory().setContents((ItemStack[]) s.get("contents"));
            p.getInventory().setArmorContents((ItemStack[]) s.get("armor"));
            p.getInventory().setExtraContents((ItemStack[]) s.get("extra"));
            p.setLevel((Integer)s.get("level")); p.setExp((Float)s.get("exp"));
            p.setFoodLevel((Integer)s.get("food")); p.setSaturation((Float)s.get("saturation"));
            String gm = (String)s.get("gameMode");
            p.setGameMode(GameMode.valueOf(gm));
            World w = Bukkit.getWorld((String)s.get("locationWorld"));
            if (w != null) {
                Location loc = new Location(w, (Double)s.get("locationX"), (Double)s.get("locationY"),
                        (Double)s.get("locationZ"), (Float)s.get("yaw"), (Float)s.get("pitch"));
                p.teleport(loc);
            }
            double health = (Double)s.get("health");
            p.setHealth(Math.max(1.0, Math.min(health, p.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH).getValue())));
            data.set("backups." + id, null); saveData();
            p.sendMessage("§aDein ursprünglicher Spielstand wurde wiederhergestellt.");
        } catch (Exception e) {
            getLogger().severe("Restore failed for " + p.getName() + ": " + e.getMessage());
            p.sendMessage("§cDein gespeicherter Spielstand konnte nicht automatisch geladen werden. Bitte Admin informieren.");
        }
    }

    private void giveKit(Player p) {
        String encoded = getConfig().getString("kit");
        if (encoded == null) { p.sendMessage("§cEs wurde noch kein Kit gespeichert. Admin: /pvp setkit"); return; }
        try {
            ItemStack[] kit = (ItemStack[]) decode(encoded);
            p.getInventory().clear(); p.getInventory().setContents(kit);
            p.getInventory().setArmorContents((ItemStack[]) decode(getConfig().getString("kitArmor", encode(new ItemStack[4]))));
            p.getInventory().setExtraContents(new ItemStack[ p.getInventory().getExtraContents().length ]);
            p.setHealth(p.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH).getValue());
            p.setFoodLevel(20); p.setSaturation(20f); p.setFireTicks(0);
        } catch (Exception e) { getLogger().severe("Kit load failed: " + e.getMessage()); }
    }

    private void startMatch(Player a, Player b) {
        try { backup(a); backup(b); }
        catch (Exception ex) { restore(a); restore(b); return; }
        opponents.put(a.getUniqueId(), b.getUniqueId()); opponents.put(b.getUniqueId(), a.getUniqueId());
        Location s1 = readLocation("spawn1"), s2 = readLocation("spawn2");
        if (s1 == null || s2 == null) {
            a.sendMessage("§cDie Arena-Spawns wurden noch nicht gesetzt.");
            b.sendMessage("§cDie Arena-Spawns wurden noch nicht gesetzt.");
            restore(a); restore(b); opponents.remove(a.getUniqueId()); opponents.remove(b.getUniqueId()); return;
        }
        a.teleport(s1); b.teleport(s2); giveKit(a); giveKit(b);
        a.sendMessage("§aGegner gefunden: §e" + b.getName()); b.sendMessage("§aGegner gefunden: §e" + a.getName());
    }

    private void finish(Player p, String reason) {
        UUID id = p.getUniqueId();
        if (!ending.add(id)) return;
        UUID otherId = opponents.remove(id);
        if (otherId != null) opponents.remove(otherId);
        Player other = otherId == null ? null : Bukkit.getPlayer(otherId);
        if (other != null) {
            ending.add(otherId);
            other.sendMessage(reason);
            restore(other);
            ending.remove(otherId);
        }
        p.sendMessage(reason);
        restore(p);
        Bukkit.getScheduler().runTaskLater(this, () -> { ending.remove(id); if (otherId != null) ending.remove(otherId); }, 2L);
    }

    @EventHandler public void onDeath(PlayerDeathEvent e) {
        Player p = e.getEntity();
        if (!opponents.containsKey(p.getUniqueId())) return;
        e.getDrops().clear(); e.setDroppedExp(0); e.setKeepInventory(true); e.setKeepLevel(true);
        UUID otherId = opponents.get(p.getUniqueId());
        Player winner = otherId == null ? null : Bukkit.getPlayer(otherId);
        Bukkit.getScheduler().runTask(this, () -> {
            if (winner != null) {
                winner.sendMessage("§aDu hast das 1v1 gewonnen!");
                opponents.remove(winner.getUniqueId());
                restore(winner);
            }
            opponents.remove(p.getUniqueId());
            pendingRespawnRestore.add(p.getUniqueId());
            p.sendMessage("§eDas Match ist beendet. Dein Spielstand wird nach dem Respawn wiederhergestellt.");
        });
    }

    @EventHandler public void onRespawn(PlayerRespawnEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        if (!pendingRespawnRestore.remove(id)) return;
        Bukkit.getScheduler().runTaskLater(this, () -> restore(e.getPlayer()), 1L);
    }

    @EventHandler public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        queue.remove(p.getUniqueId());
        UUID otherId = opponents.get(p.getUniqueId());
        if (otherId != null) {
            Player other = Bukkit.getPlayer(otherId);
            if (other != null) finish(other, "§eDein Gegner hat den Server verlassen. Du hast gewonnen!");
            // Keep the quitter's durable backup; it will be restored on their next login.
            opponents.remove(p.getUniqueId()); opponents.remove(otherId);
        }
    }

    @EventHandler public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        if (data.contains("backups." + p.getUniqueId())) {
            Bukkit.getScheduler().runTaskLater(this, () -> restore(p), 2L);
        }
    }

    @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            sender.sendMessage("§6/pvp join, leave, setlobby, setspawn1, setspawn2, setkit");
            return true;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (!(sender instanceof Player p)) { sender.sendMessage("Only players can use this command."); return true; }
        if (sub.equals("join")) {
            if (opponents.containsKey(p.getUniqueId()) || queue.contains(p.getUniqueId())) { p.sendMessage("§cDu bist bereits in der Queue oder im Match."); return true; }
            queue.addLast(p.getUniqueId());
            Location lobby = readLocation("lobby");
            if (lobby != null) p.teleport(lobby);
            p.sendMessage("§aDu bist der PvP-Queue beigetreten.");
            while (queue.size() >= 2) {
                Player a = Bukkit.getPlayer(queue.removeFirst()), b = Bukkit.getPlayer(queue.removeFirst());
                if (a != null && b != null && a.isOnline() && b.isOnline()) { startMatch(a, b); break; }
            }
            return true;
        }
        if (sub.equals("leave")) {
            if (queue.remove(p.getUniqueId())) p.sendMessage("§eDu hast die Queue verlassen.");
            else p.sendMessage("§cDu bist nicht in der Queue.");
            return true;
        }
        if (!p.hasPermission("pvpqueue.admin")) { p.sendMessage("§cDafür hast du keine Rechte."); return true; }
        switch (sub) {
            case "setlobby" -> { setLocation("lobby", p.getLocation()); p.sendMessage("§aPvP-Lobby gespeichert."); }
            case "setspawn1" -> { setLocation("spawn1", p.getLocation()); p.sendMessage("§aSpawn 1 gespeichert."); }
            case "setspawn2" -> { setLocation("spawn2", p.getLocation()); p.sendMessage("§aSpawn 2 gespeichert."); }
            case "setkit" -> {
                try {
                    getConfig().set("kit", encode(p.getInventory().getContents()));
                    getConfig().set("kitArmor", encode(p.getInventory().getArmorContents()));
                    saveConfig(); p.sendMessage("§aDein Inventar und deine Rüstung wurden als Kit gespeichert.");
                } catch (Exception ex) { p.sendMessage("§cKit konnte nicht gespeichert werden."); }
            }
            default -> p.sendMessage("§6/pvp join, leave, setlobby, setspawn1, setspawn2, setkit");
        }
        return true;
    }
}
