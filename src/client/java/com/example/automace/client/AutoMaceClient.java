package com.example.automace.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.equipment.Equippable;
import org.lwjgl.glfw.GLFW;

public class AutoMaceClient implements ClientModInitializer {

    private static KeyMapping toggleKey;
    private static boolean isEnabled = false;
    private static int comboStep = 0;
    private static int tickDelay = 0;

    @Override
    public void onInitializeClient() {
        // ลงทะเบียนหมวดหมู่และปุ่มเปิด/ปิดเริ่มต้นเป็นปุ่ม " (GLFW_KEY_APOSTROPHE) สำหรับ MC 26.3
        KeyMapping.Category category = KeyMapping.Category.register(
                ResourceLocation.fromNamespaceAndPath("automace", "general")
        );

        toggleKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.automace.toggle",
                InputConstants.Type.KEYSYM,
                GLFW.GLFW_KEY_APOSTROPHE,
                category
        ));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.player == null || client.level == null) return;

            // กดปุ่ม " เพื่อเปิด/ปิด
            while (toggleKey.consumeClick()) {
                if (!isEnabled) {
                    if (hasRequiredItems(client.player)) {
                        isEnabled = true;
                        comboStep = 1;
                        client.player.displayClientMessage(Component.literal("§a[AutoMace] เปิดใช้งาน"), true);
                    } else {
                        client.player.displayClientMessage(Component.literal("§c[AutoMace] ของไม่ครบ (ต้องมี Mace, Elytra, เกราะอก, พลุ)"), true);
                    }
                } else {
                    disableMod(client.player, "§e[AutoMace] ปิดใช้งาน");
                }
            }

            if (!isEnabled) return;

            // เช็กตลอดเวลาว่าของยังอยู่ครบไหม ถ้าหมดหรือหายให้ปิดทันที
            if (!hasRequiredItems(client.player)) {
                disableMod(client.player, "§c[AutoMace] ปิดอัตโนมัติ: ไอเทมในตัวไม่ครบ");
                return;
            }

            // รันลำดับคอมโบ
            runMaceCombo(client);
        });
    }

    private void disableMod(LocalPlayer player, String message) {
        isEnabled = false;
        comboStep = 0;
        tickDelay = 0;
        player.displayClientMessage(Component.literal(message), true);
    }

    // เช็กไอเทม 4 อย่าง: Mace, Elytra, Chestplate, Firework
    private boolean hasRequiredItems(LocalPlayer player) {
        boolean hasMace = false;
        boolean hasElytra = false;
        boolean hasChestplate = false;
        boolean hasFirework = false;

        // เช็กชุดเกราะที่สวมใส่อยู่ (ช่องอก)
        ItemStack equippedChest = player.getItemBySlot(EquipmentSlot.CHEST);
        if (equippedChest.is(Items.ELYTRA)) hasElytra = true;
        if (isChestplate(equippedChest)) hasChestplate = true;

        // เช็กในกระเป๋าทั้งหมด (ช่อง 0 - 35)
        Inventory inv = player.getInventory();
        for (int i = 0; i < 36; i++) {
            ItemStack stack = inv.getItem(i);
            if (stack.is(Items.MACE)) hasMace = true;
            if (stack.is(Items.ELYTRA)) hasElytra = true;
            if (isChestplate(stack)) hasChestplate = true;
            if (stack.is(Items.FIREWORK_ROCKET)) hasFirework = true;
        }

        // เช็กมือซ้าย (Offhand)
        if (player.getOffhandItem().is(Items.FIREWORK_ROCKET)) {
            hasFirework = true;
        }

        return hasMace && hasElytra && hasChestplate && hasFirework;
    }

    private boolean isChestplate(ItemStack stack) {
        if (stack.isEmpty() || stack.is(Items.ELYTRA)) return false;
        Equippable equippable = stack.get(DataComponents.EQUIPPABLE);
        return equippable != null && equippable.slot() == EquipmentSlot.CHEST;
    }

    // ลำดับการสลับของอัตโนมัติ
    private void runMaceCombo(Minecraft client) {
        LocalPlayer player = client.player;
        if (player == null) return;

        if (tickDelay > 0) {
            tickDelay--;
            return;
        }

        switch (comboStep) {
            case 1: // ขั้นที่ 1: สลับใส่ Elytra และกระโดดกางปีก
                if (!player.getItemBySlot(EquipmentSlot.CHEST).is(Items.ELYTRA)) {
                    swapChestSlotWithItem(client, Items.ELYTRA);
                }
                if (player.onGround()) {
                    player.jumpFromGround();
                    tickDelay = 2;
                } else {
                    player.startFallFlying();
                    comboStep = 2;
                    tickDelay = 1;
                }
                break;

            case 2: // ขั้นที่ 2: จุดพลุพุ่งขึ้นฟ้า
                if (player.isFallFlying()) {
                    useFirework(client);
                    comboStep = 3;
                    tickDelay = 6;
                }
                break;

            case 3: // ขั้นที่ 3: สลับกลับเป็นเสื้อเกราะ และถือค้อน Mace เตรียมทุบ
                swapChestSlotWithChestplate(client);
                selectHotbarItem(player, Items.MACE);

                if (player.onGround()) {
                    disableMod(player, "§a[AutoMace] จบคอมโบ");
                }
                break;
        }
    }

    private void swapChestSlotWithItem(Minecraft client, Item targetItem) {
        if (client.player == null || client.gameMode == null) return;
        int slot = findInventorySlot(client.player, targetItem);
        if (slot != -1) {
            int containerId = client.player.inventoryMenu.containerId;
            int screenSlot = slot < 9 ? slot + 36 : slot;
            client.gameMode.handleInventoryMouseClick(containerId, screenSlot, 0, ClickType.PICKUP, client.player);
            client.gameMode.handleInventoryMouseClick(containerId, 6, 0, ClickType.PICKUP, client.player);
            client.gameMode.handleInventoryMouseClick(containerId, screenSlot, 0, ClickType.PICKUP, client.player);
        }
    }

    private void swapChestSlotWithChestplate(Minecraft client) {
        if (client.player == null || client.gameMode == null) return;
        Inventory inv = client.player.getInventory();
        for (int i = 0; i < 36; i++) {
            if (isChestplate(inv.getItem(i))) {
                int containerId = client.player.inventoryMenu.containerId;
                int screenSlot = i < 9 ? i + 36 : i;
                client.gameMode.handleInventoryMouseClick(containerId, screenSlot, 0, ClickType.PICKUP, client.player);
                client.gameMode.handleInventoryMouseClick(containerId, 6, 0, ClickType.PICKUP, client.player);
                client.gameMode.handleInventoryMouseClick(containerId, screenSlot, 0, ClickType.PICKUP, client.player);
                break;
            }
        }
    }

    private void useFirework(Minecraft client) {
        if (client.player == null || client.gameMode == null) return;
        if (client.player.getOffhandItem().is(Items.FIREWORK_ROCKET)) {
            client.gameMode.useItem(client.player, InteractionHand.OFF_HAND);
            return;
        }
        if (selectHotbarItem(client.player, Items.FIREWORK_ROCKET)) {
            client.gameMode.useItem(client.player, InteractionHand.MAIN_HAND);
        }
    }

    private boolean selectHotbarItem(LocalPlayer player, Item item) {
        for (int i = 0; i < 9; i++) {
            if (player.getInventory().getItem(i).is(item)) {
                player.getInventory().setSelectedSlot(i);
                return true;
            }
        }
        return false;
    }

    private int findInventorySlot(LocalPlayer player, Item item) {
        for (int i = 0; i < 36; i++) {
            if (player.getInventory().getItem(i).is(item)) {
                return i;
            }
        }
        return -1;
    }
}
