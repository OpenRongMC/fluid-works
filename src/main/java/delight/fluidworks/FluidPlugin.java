package delight.fluidworks;

import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

public final class FluidPlugin extends JavaPlugin {
    public static final int BUCKET = 1000;
    public static final int BOTTLE = 250;
    public static final int TANK = 16000;

    private static FluidPlugin instance;
    private final Map<String, FluidType> fluids = new HashMap<>();
    private final Map<String, FluidType> byBucket = new HashMap<>();
    private final Map<String, FluidType> byBottle = new HashMap<>();
    private final Map<String, Held> tanks = new java.util.concurrent.ConcurrentHashMap<>();
    private NamespacedKey fluidKey;
    private NamespacedKey amountKey;
    private io.papermc.paper.threadedregions.scheduler.ScheduledTask tickTask;
    private io.papermc.paper.threadedregions.scheduler.ScheduledTask saveTask;

    public static FluidPlugin api() {
        return instance;
    }

    @Override
    public void onEnable() {
        instance = this;
        fluidKey = new NamespacedKey(this, "fluid");
        amountKey = new NamespacedKey(this, "amount");
        loadFluids();
        loadTanks();
        TankListener listener = new TankListener(this);
        getServer().getPluginManager().registerEvents(listener, this);
        tickTask = getServer().getGlobalRegionScheduler().runAtFixedRate(this, t -> listener.tick(), 10L, 10L);
        saveTask = getServer().getGlobalRegionScheduler().runAtFixedRate(this, t -> saveTanks(), 1200L, 1200L);
        getLogger().info("Delight Fluids loaded " + fluids.size() + " fluids.");
    }

    @Override
    public void onDisable() {
        if (tickTask != null) tickTask.cancel();
        if (saveTask != null) saveTask.cancel();
        saveTanks();
        instance = null;
    }

    public NamespacedKey fluidKey() {
        return fluidKey;
    }

    public NamespacedKey amountKey() {
        return amountKey;
    }

    public FluidType fluid(String id) {
        return fluids.get(id);
    }

    public FluidType byContainer(ItemStack stack) {
        String id = ItemMaker.id(stack);
        if (id == null) {
            return null;
        }
        String stored = stack.getItemMeta() == null ? null : stack.getItemMeta().getPersistentDataContainer().get(fluidKey, PersistentDataType.STRING);
        if (stored != null) {
            return fluids.get(stored);
        }
        FluidType type = byBucket.get(id);
        if (type != null) {
            return type;
        }
        return byBottle.get(id);
    }

    public boolean isEmptyBucket(ItemStack stack) {
        return "minecraft:bucket".equals(ItemMaker.id(stack));
    }

    public boolean isEmptyBottle(ItemStack stack) {
        return "minecraft:glass_bottle".equals(ItemMaker.id(stack));
    }

    public int units(ItemStack stack) {
        if (stack == null || stack.getItemMeta() == null) {
            return isEmptyBucket(stack) || isEmptyBottle(stack) ? 0 : BUCKET;
        }
        Integer stored = stack.getItemMeta().getPersistentDataContainer().get(amountKey, PersistentDataType.INTEGER);
        if (stored != null) {
            return stored;
        }
        String id = ItemMaker.id(stack);
        if (byBottle.containsKey(id) || isEmptyBottle(stack)) {
            return isEmptyBottle(stack) ? 0 : BOTTLE;
        }
        return BUCKET;
    }

    public Held tank(Location location) {
        return tanks.computeIfAbsent(key(location), ignored -> new Held());
    }

    public Held peek(Location location) {
        return tanks.get(key(location));
    }

    public void forget(Location location) {
        tanks.remove(key(location));
    }

    public Map<String, Held> tanks() {
        return tanks;
    }

    private void loadFluids() {
        try (var stream = getResource("fluids.yml")) {
            if (stream == null) {
                return;
            }
            YamlConfiguration yaml;
            try (var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
                yaml = YamlConfiguration.loadConfiguration(reader);
            }
            ConfigurationSection section = yaml.getConfigurationSection("fluids");
            if (section == null) {
                return;
            }
            for (String id : section.getKeys(false)) {
                FluidType type = new FluidType(id, section.getString(id + ".bucket", ""), section.getString(id + ".bottle", ""));
                fluids.put(id, type);
                if (!type.bucket().isEmpty()) {
                    byBucket.put(type.bucket(), type);
                }
                if (!type.bottle().isEmpty()) {
                    byBottle.put(type.bottle(), type);
                }
            }
        } catch (IOException ex) {
            getLogger().warning("Could not load fluids.yml: " + ex.getMessage());
        }
    }

    private void loadTanks() {
        File file = new File(getDataFolder(), "tanks.yml");
        if (!file.exists()) {
            return;
        }
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        for (String key : yaml.getKeys(false)) {
            Held held = new Held();
            held.fluid = yaml.getString(key + ".fluid");
            held.amount = yaml.getInt(key + ".amount");
            held.soak = yaml.getInt(key + ".soak");
            held.soakItem = yaml.getString(key + ".item");
            tanks.put(key, held);
        }
    }

    public void saveTanks() {
        YamlConfiguration yaml = new YamlConfiguration();
        for (Map.Entry<String, Held> entry : tanks.entrySet()) {
            Held held = entry.getValue();
            if (held.amount <= 0 && (held.soakItem == null || held.soakItem.isEmpty())) {
                continue;
            }
            yaml.set(entry.getKey() + ".fluid", held.fluid);
            yaml.set(entry.getKey() + ".amount", held.amount);
            yaml.set(entry.getKey() + ".soak", held.soak);
            yaml.set(entry.getKey() + ".item", held.soakItem);
        }
        try {
            yaml.save(new File(getDataFolder(), "tanks.yml"));
        } catch (IOException ex) {
            getLogger().warning("Could not save tanks: " + ex.getMessage());
        }
    }

    public static String key(Location location) {
        return location.getWorld().getUID() + ":" + location.getBlockX() + ":" + location.getBlockY() + ":" + location.getBlockZ();
    }

    public static final class Held {
        public String fluid;
        public int amount;
        public int soak;
        public String soakItem;
    }

    public record FluidType(String id, String bucket, String bottle) {
    }
}
