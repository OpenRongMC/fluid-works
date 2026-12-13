package delight.fluidworks;

import net.momirealms.craftengine.bukkit.api.event.CustomBlockBreakEvent;
import net.momirealms.craftengine.bukkit.api.event.CustomBlockInteractEvent;
import net.momirealms.craftengine.bukkit.api.event.CustomBlockPlaceEvent;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.util.HashMap;
import java.util.Map;

public final class TankListener implements Listener {
    private final FluidPlugin plugin;

    public TankListener(FluidPlugin plugin) {
        this.plugin = plugin;
    }

    public void tick() {
        for (Map.Entry<String, FluidPlugin.Held> entry : new HashMap<>(plugin.tanks()).entrySet()) {
            soak(entry.getKey(), entry.getValue());
        }
    }

    @EventHandler
    public void onPlace(CustomBlockPlaceEvent event) {
        if (!isTank(event.customBlock().id().asString())) {
            return;
        }
        ItemStack hand = event.getPlayer().getInventory().getItemInMainHand();
        FluidPlugin.Held held = plugin.tank(event.location());
        if (hand != null && hand.getItemMeta() != null) {
            held.fluid = hand.getItemMeta().getPersistentDataContainer().get(plugin.fluidKey(), PersistentDataType.STRING);
            Integer amount = hand.getItemMeta().getPersistentDataContainer().get(plugin.amountKey(), PersistentDataType.INTEGER);
            held.amount = amount == null ? 0 : amount;
        }
    }

    @EventHandler
    public void onBreak(CustomBlockBreakEvent event) {
        if (!isTank(event.customBlock().id().asString())) {
            return;
        }
        FluidPlugin.Held held = plugin.peek(event.location());
        plugin.forget(event.location());
        if (held == null) {
            return;
        }
        if (held.soakItem != null && !held.soakItem.isEmpty()) {
            ItemStack soaking = ItemMaker.create(held.soakItem, 1);
            if (soaking != null) {
                event.location().getWorld().dropItemNaturally(event.location(), soaking);
            }
        }
        if (held.amount <= 0 || held.fluid == null) {
            return;
        }
        event.setDropItems(false);
        ItemStack tank = ItemMaker.create(event.customBlock().id().asString(), 1);
        if (tank != null) {
            ItemMaker.markFluid(tank, held.fluid, held.amount);
            event.location().getWorld().dropItemNaturally(event.location(), tank);
        }
    }

    @EventHandler
    public void onUse(CustomBlockInteractEvent event) {
        if (event.action() != CustomBlockInteractEvent.Action.RIGHT_CLICK) {
            return;
        }
        String id = event.customBlock().id().asString();
        if (!isTank(id)) {
            return;
        }
        event.setCancelled(true);
        Player player = event.getPlayer();
        ItemStack hand = player.getInventory().getItemInMainHand();
        FluidPlugin.Held held = plugin.tank(event.location());
        if (plugin.isEmptyBucket(hand)) {
            drain(player, hand, held, FluidPlugin.BUCKET, false);
            return;
        }
        if (plugin.isEmptyBottle(hand)) {
            drain(player, hand, held, FluidPlugin.BOTTLE, true);
            return;
        }
        FluidPlugin.FluidType poured = plugin.byContainer(hand);
        if (poured != null && plugin.units(hand) > 0) {
            fill(player, hand, held, poured, plugin.units(hand));
            return;
        }
        String soak = soakInput(ItemMaker.id(hand), held.fluid);
        if (soak != null && held.amount >= FluidPlugin.BOTTLE && (held.soakItem == null || held.soakItem.isEmpty())) {
            held.soakItem = ItemMaker.id(hand);
            held.soak = 0;
            hand.setAmount(hand.getAmount() - 1);
            player.sendMessage("Soaking " + held.soakItem + ".");
            return;
        }
        player.sendMessage(held.amount <= 0 || held.fluid == null
                ? "Tank is empty. It holds 16 buckets."
                : held.fluid + " " + held.amount + "/" + FluidPlugin.TANK);
    }

    private void fill(Player player, ItemStack hand, FluidPlugin.Held held, FluidPlugin.FluidType type, int units) {
        if (held.amount > 0 && held.fluid != null && !held.fluid.equals(type.id())) {
            player.sendMessage("That tank already holds " + held.fluid + ".");
            return;
        }
        if (held.amount + units > FluidPlugin.TANK) {
            player.sendMessage("The tank is full.");
            return;
        }
        held.fluid = type.id();
        held.amount += units;
        hand.setAmount(hand.getAmount() - 1);
        ItemStack empty = units >= FluidPlugin.BUCKET
                ? new ItemStack(Material.BUCKET)
                : new ItemStack(Material.GLASS_BOTTLE);
        give(player, empty);
    }

    private void drain(Player player, ItemStack hand, FluidPlugin.Held held, int units, boolean bottle) {
        if (held.fluid == null || held.amount < units) {
            player.sendMessage("Not enough fluid.");
            return;
        }
        FluidPlugin.FluidType type = plugin.fluid(held.fluid);
        if (type == null) {
            return;
        }
        String resultId = bottle ? type.bottle() : type.bucket();
        if (resultId == null || resultId.isEmpty()) {
            player.sendMessage(held.fluid + " has no " + (bottle ? "bottle" : "bucket") + ".");
            return;
        }
        ItemStack filled = ItemMaker.create(resultId, 1);
        if (filled == null) {
            return;
        }
        if (bottle && filled.getType() == Material.GLASS_BOTTLE) {
            ItemMaker.markFluid(filled, type.id(), FluidPlugin.BOTTLE);
        }
        held.amount -= units;
        if (held.amount <= 0) {
            held.amount = 0;
            held.fluid = null;
        }
        hand.setAmount(hand.getAmount() - 1);
        give(player, filled);
    }

    private void soak(String key, FluidPlugin.Held held) {
        if (held.soakItem == null || held.soakItem.isEmpty() || held.fluid == null || held.amount < FluidPlugin.BOTTLE) {
            return;
        }
        String result = soakResult(held.soakItem, held.fluid);
        if (result == null) {
            return;
        }
        held.soak += 10;
        int need = held.soakItem.endsWith("_concrete_powder") ? 40 : 100;
        if (held.soak < need) {
            return;
        }
        held.soak = 0;
        held.amount -= FluidPlugin.BOTTLE;
        if (held.amount <= 0) {
            held.amount = 0;
            held.fluid = null;
        }
        Location location = location(key);
        held.soakItem = null;
        if (location != null && location.getWorld() != null) {
            ItemStack made = ItemMaker.create(result, 1);
            if (made != null) {
                plugin.getServer().getRegionScheduler().run(plugin, location, t ->
                        location.getWorld().dropItemNaturally(location, made));
            }
        }
    }

    private String soakInput(String id, String fluid) {
        return soakResult(id, fluid) == null ? null : id;
    }

    private String soakResult(String id, String fluid) {
        if (id == null || fluid == null) {
            return null;
        }
        if ("water".equals(fluid) && "minecraft:wheat".equals(id)) {
            return "farmersdelight:wheat_dough";
        }
        if ("water".equals(fluid) && id.startsWith("minecraft:") && id.endsWith("_concrete_powder")) {
            return id.substring(0, id.length() - "_powder".length());
        }
        return null;
    }

    private void give(Player player, ItemStack stack) {
        var left = player.getInventory().addItem(stack);
        for (ItemStack extra : left.values()) {
            player.getWorld().dropItemNaturally(player.getLocation(), extra);
        }
    }

    private boolean isTank(String id) {
        int colon = id.indexOf(':');
        String path = colon < 0 ? id : id.substring(colon + 1);
        return "fluid_tank".equals(path) || "glass_fluid_tank".equals(path);
    }

    private Location location(String key) {
        String[] parts = key.split(":");
        if (parts.length < 4) {
            return null;
        }
        try {
            var world = plugin.getServer().getWorld(java.util.UUID.fromString(parts[0]));
            if (world == null) {
                return null;
            }
            int x = Integer.parseInt(parts[1]);
            int y = Integer.parseInt(parts[2]);
            int z = Integer.parseInt(parts[3]);
            if (!world.isChunkLoaded(x >> 4, z >> 4)) {
                return null;
            }
            return new Location(world, x, y, z);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
