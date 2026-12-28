package com.example.itemwright.client;

import com.example.itemwright.ItemwrightMod;
import com.example.itemwright.forge.ForgeMenu;
import com.example.itemwright.forge.ForgeOption;
import com.example.itemwright.forge.Forges;
import com.example.itemwright.network.ForgeOptionsPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;

import java.util.List;

/** The window of a forge. It looks like the one of an enchanting table, with a list you can scroll through. */
public final class ForgeScreen extends AbstractContainerScreen<ForgeMenu> {
    private static final ResourceLocation BACKGROUND = ResourceLocation.fromNamespaceAndPath(ItemwrightMod.MODID, "textures/gui/forge.png");
    private static final ResourceLocation ROW = ResourceLocation.withDefaultNamespace("container/enchanting_table/enchantment_slot");
    private static final ResourceLocation ROW_POINTED = ResourceLocation.withDefaultNamespace("container/enchanting_table/enchantment_slot_highlighted");
    private static final ResourceLocation ROW_OFF = ResourceLocation.withDefaultNamespace("container/enchanting_table/enchantment_slot_disabled");
    private static final int LEFT = 9, TOP = 76, WIDTH = 154, HEIGHT = 19, ROWS = 3;

    private int scroll;
    /** What the player clicked to see how it's made. */
    private List<ItemStack> example = List.of();

    public ForgeScreen(ForgeMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageHeight = 230;
        inventoryLabelY = ForgeMenu.INVENTORY_Y - 11;
    }

    public static void receive(ForgeOptionsPayload payload) {
        if (Minecraft.getInstance().player != null && Minecraft.getInstance().player.containerMenu instanceof ForgeMenu menu
                && menu.containerId == payload.window()) menu.shown = payload;
    }

    private List<ForgeOption> options() { return menu.shown == null ? List.of() : menu.shown.options(); }

    private int lastScroll() { return Math.max(0, options().size() - ROWS); }

    /** The option under the mouse, or -1. */
    private int pointedAt(double mouseX, double mouseY) {
        if (!isHovering(LEFT, TOP, WIDTH, HEIGHT * ROWS - 1, mouseX, mouseY)) return -1;
        int index = scroll + (int) (mouseY - topPos - TOP) / HEIGHT;
        return index < options().size() ? index : -1;
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        scroll = Math.min(scroll, lastScroll()); // the list can get shorter at any time
        graphics.blit(BACKGROUND, leftPos, topPos, 0, 0, imageWidth, imageHeight);
        int part = Math.round(menu.progress() * 24);
        graphics.blit(BACKGROUND, leftPos + 67, topPos + 36, 176, 0, part, 16);
        int pointed = pointedAt(mouseX, mouseY);
        for (int row = 0; row < ROWS && scroll + row < options().size(); row++) {
            ForgeOption option = options().get(scroll + row);
            int x = leftPos + LEFT, y = topPos + TOP + row * HEIGHT;
            boolean light = option.ready() && pointed == scroll + row;
            graphics.blitSprite(!option.ready() ? ROW_OFF : light ? ROW_POINTED : ROW, x, y, WIDTH, HEIGHT);
            graphics.renderFakeItem(option.icon(), x + 2, y + 1);
            graphics.renderItemDecorations(font, option.icon(), x + 2, y + 1);
            text(graphics, option.name(), x + 21, y + 1, light ? 0xFFFF80 : option.ready() ? 0xFFFFFF : 0xB0A890);
            text(graphics, option.note(), x + 21, y + 10, option.ready() ? 0x80FF20 : option.id() == ForgeOption.EXAMPLE ? 0xE8D8A0 : 0xE08060);
        }
        if (options().isEmpty() && menu.shown != null) {
            graphics.drawWordWrap(font, Component.literal(menu.slots.stream().limit(14).anyMatch(Slot::hasItem) ? "This forge can't do anything with this"
                    : "There are no forges in config/itemwright/forges"), leftPos + LEFT + 4, topPos + TOP + 6, WIDTH - 8, 0xB0A890);
        }
        showExample(graphics, pointed);
        if (lastScroll() > 0) {
            int size = Math.max(8, HEIGHT * ROWS * ROWS / options().size());
            int y = topPos + TOP + (HEIGHT * ROWS - size) * scroll / lastScroll();
            graphics.fill(leftPos + LEFT + WIDTH + 1, y, leftPos + LEFT + WIDTH + 4, y + size, 0xFF555555);
        }
    }

    /** Shows what belongs in the grid, faintly, in the places that are still empty. */
    private void showExample(GuiGraphics graphics, int pointed) {
        if (!options().isEmpty() && options().getFirst().id() == ForgeOption.IN_GRID) return; // it's right already
        List<ItemStack> grid = pointed >= 0 && !options().get(pointed).grid().isEmpty() ? options().get(pointed).grid() : example;
        for (int i = 0; i < grid.size(); i++) {
            if (grid.get(i).isEmpty() || menu.getSlot(i).hasItem()) continue;
            int x = leftPos + menu.getSlot(i).x, y = topPos + menu.getSlot(i).y;
            graphics.renderFakeItem(grid.get(i), x, y);
            graphics.fill(RenderType.guiGhostRecipeOverlay(), x, y, x + 16, y + 16, 0x908B8B8B);
            graphics.renderItemDecorations(font, grid.get(i), x, y);
        }
    }

    /** One line, cut off where the row ends. */
    private void text(GuiGraphics graphics, Component text, int x, int y, int color) {
        int room = WIDTH - 23;
        String words = text.getString(); // without its own colors, because dark ones can't be read here
        graphics.drawString(font, font.width(words) <= room ? words : font.plainSubstrByWidth(words, room - font.width("...")) + "...", x, y, color);
    }

    @Override
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        Component name = menu.shown == null ? title : menu.shown.title();
        // A color that's fine on a dark item isn't always readable on this gray, so only the words are used.
        graphics.drawString(font, font.plainSubstrByWidth(name.getString(), imageWidth - 16), titleLabelX, titleLabelY, 0x404040, false);
        graphics.drawString(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, 0x404040, false);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        renderTooltip(graphics, mouseX, mouseY);
        int pointed = pointedAt(mouseX, mouseY);
        if (pointed >= 0 && menu.getCarried().isEmpty()) graphics.renderComponentTooltip(font, options().get(pointed).details(), mouseX, mouseY);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        int pointed = pointedAt(mouseX, mouseY);
        if (pointed < 0 || button != 0) return super.mouseClicked(mouseX, mouseY, button);
        ForgeOption option = options().get(pointed);
        if (!option.grid().isEmpty()) example = ItemStack.listMatches(example, option.grid()) ? List.of() : option.grid();
        else if (option.ready()) {
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1));
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, option.id());
        }
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (!isHovering(LEFT, TOP, WIDTH + 5, HEIGHT * ROWS, mouseX, mouseY)) return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
        scroll = Mth.clamp(scroll - (int) Math.signum(scrollY), 0, lastScroll());
        return true;
    }

    @SuppressWarnings("removal") // older NeoForge versions still need "bus"
    @EventBusSubscriber(modid = ItemwrightMod.MODID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    static final class Registration {
        @SubscribeEvent
        static void onScreens(RegisterMenuScreensEvent event) { event.register(Forges.MENU.get(), ForgeScreen::new); }
    }
}
