package com.eastrane.cozypins.client;

import com.eastrane.cozypins.pin.PinStore;
import com.eastrane.cozypins.pin.PinnedRecipe;
import com.eastrane.cozypins.pin.RecipeCapture;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiComponent;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * Screens-only overlay: pin buttons inside JEI's recipe screen, pinned cards
 * inside JEI and container/inventory screens. Nothing renders in the world HUD.
 */
public class PinOverlay {
    private static final int SLOT = 18;
    private static final int PAD = 4;
    private static final int GAP = 6;
    private static final int ARROW_W = 20;
    private static final int ICON_W = 16;
    private static final int CLOSE_COL_W = 12;

    // JEI screen scan cache. JEI reuses ONE RecipesGui instance across recipe
    // navigation, so validate against its live layout list (identity/size/ends).
    private Screen cachedScreen;
    private Object cachedListRef;
    private int cachedListSize = -1;
    private Object cachedFirst;
    private Object cachedLast;
    private List<RecipeCapture.CapturedLayout> cachedLayouts = new ArrayList<>();

    // Last container screen seen; used to return there after a transfer
    // clicked from JEI's recipe screen (menu stays alive underneath JEI).
    private AbstractContainerScreen<?> lastContainerScreen;

    private PinnedRecipe dragging;
    private int dragOffX;
    private int dragOffY;
    private ItemStack hoveredStack;
    private com.eastrane.cozypins.pin.PinnedRecipe.Slot hoveredSlot;

    // ---------- rendering ----------

    private PinnedRecipe categoryHoverPin;
    private int categoryHoverCx;

    // LOWEST priority: JEI draws its ingredient list on this same event at
    // default priority; drawing after it keeps JEI icons from bleeding over cards.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onDrawScreen(ScreenEvent.Render.Post event) {
        Screen screen = event.getScreen();
        if (screen == null) return;
        PoseStack pose = event.getPoseStack();

        // JEI/vanilla draw item icons at raised Z on their own stacks, so depth
        // tests let them poke through our fills. Draw with depth test off
        // (painter's order wins); item code re-enables it, so we re-disable
        // before each fill batch below.
        RenderSystem.disableDepthTest();
        // GUI fills don't overwrite icon depth, and the item renderer
        // re-enables depth testing internally -- JEI icons drawn underneath
        // leave stale depth that slices our icons. Clear it; we redraw
        // everything after JEI anyway (LOWEST priority above).
        org.lwjgl.opengl.GL11.glClearDepth(1.0);
        org.lwjgl.opengl.GL11.glClear(org.lwjgl.opengl.GL11.GL_DEPTH_BUFFER_BIT);
        if (screen instanceof AbstractContainerScreen<?> acs) {
            lastContainerScreen = acs;
        }
        boolean jei = RecipeCapture.isJeiRecipesScreen(screen);
        if (jei) {
            drawPinButtons(pose, screen, event.getMouseX(), event.getMouseY());
        }
        if (jei || screen instanceof AbstractContainerScreen) {
            hoveredStack = null;
            hoveredSlot = null;
            categoryHoverPin = null;
            for (PinnedRecipe pin : new ArrayList<>(PinStore.pins())) {
                drawCard(pose, pin, event.getMouseX(), event.getMouseY());
            }
            drawCategoryLabel(pose);
            if (hoveredStack != null) {
                drawTooltip(pose, hoveredSlot, event.getMouseX(), event.getMouseY());
                // Second pass after a fresh depth clear: slot icons drawn
                // earlier may still resolve over the tooltip through the
                // shared buffer source at frame end. Painting the tooltip
                // again, last, wins regardless of pending-batch order.
                RenderSystem.disableDepthTest();
                org.lwjgl.opengl.GL11.glClearDepth(1.0);
                org.lwjgl.opengl.GL11.glClear(org.lwjgl.opengl.GL11.GL_DEPTH_BUFFER_BIT);
                drawTooltip(pose, hoveredSlot, event.getMouseX(), event.getMouseY());
            }
        }
        RenderSystem.enableDepthTest();
    }

    private List<RecipeCapture.CapturedLayout> scanCached(Screen screen) {
        List<?> raw = RecipeCapture.layoutsList(screen);
        int size = raw == null ? -1 : raw.size();
        Object first = (raw == null || raw.isEmpty()) ? null : raw.get(0);
        Object last = (raw == null || raw.isEmpty()) ? null : raw.get(raw.size() - 1);
        if (screen != cachedScreen || raw != cachedListRef || size != cachedListSize
                || first != cachedFirst || last != cachedLast) {
            cachedScreen = screen;
            cachedListRef = raw;
            cachedListSize = size;
            cachedFirst = first;
            cachedLast = last;
            cachedLayouts = RecipeCapture.scan(screen);
        }
        return cachedLayouts;
    }

    private Rect2i pinButtonRect(Rect2i border) {
        int w = 26;
        int h = 11;
        return new Rect2i(border.getX() + border.getWidth() - w - 2, border.getY() + 2, w, h);
    }

    private void drawPinButtons(PoseStack pose, Screen screen, int mouseX, int mouseY) {
        Minecraft mc = Minecraft.getInstance();
        for (RecipeCapture.CapturedLayout captured : scanCached(screen)) {
            Rect2i btn = pinButtonRect(captured.borderRect);
            boolean hover = mouseX >= btn.getX() && mouseX < btn.getX() + btn.getWidth()
                    && mouseY >= btn.getY() && mouseY < btn.getY() + btn.getHeight();
            GuiComponent.fill(pose, btn.getX(), btn.getY(), btn.getX() + btn.getWidth(), btn.getY() + btn.getHeight(),
                    hover ? 0xFF8A8A8A : 0xFF555555);
            String label = "Pin";
            int tw = mc.font.width(label);
            mc.font.drawShadow(pose, label,
                    btn.getX() + (btn.getWidth() - tw) / 2f,
                    btn.getY() + 2, 0xFFFFFF);
        }
    }

    private int groupW(List<PinnedRecipe.Slot> slots) {
        int w = SLOT;
        for (PinnedRecipe.Slot s : slots) w = Math.max(w, s.x + SLOT);
        return w;
    }

    private int groupH(List<PinnedRecipe.Slot> slots) {
        int h = SLOT;
        for (PinnedRecipe.Slot s : slots) h = Math.max(h, s.y + SLOT);
        return h;
    }

    static float scaleOf(PinnedRecipe pin) {
        return Math.max(0.4f, Math.min(3.0f, pin.scale));
    }

    private boolean hasCategoryIcon(PinnedRecipe pin) {
        var category = CozyPinsRuntime.categoryFor(pin.categoryUid);
        return category != null && category.getIcon() != null;
    }

    // Single-row card: [category icon] inputs -> outputs [x]. Decorations
    // live inside the row (the icon fits the slot-row height), so the card
    // stays one clean rectangle with no tabs, strips or protrusions.
    private int baseCardWidth(PinnedRecipe pin) {
        int leftExtra = hasCategoryIcon(pin) ? ICON_W + GAP : 0;
        return PAD + leftExtra + groupW(pin.inputs) + GAP + ARROW_W + GAP
                + groupW(pin.outputs) + GAP + CLOSE_COL_W + PAD;
    }

    private int cardWidth(PinnedRecipe pin) {
        return Math.max(1, Math.round(baseCardWidth(pin) * scaleOf(pin)));
    }

    private int closeColumnOffset(PinnedRecipe pin) {
        int leftExtra = hasCategoryIcon(pin) ? ICON_W + GAP : 0;
        return PAD + leftExtra + groupW(pin.inputs) + GAP + ARROW_W + GAP
                + groupW(pin.outputs) + GAP;
    }

    private int closeColumnX(PinnedRecipe pin, int x) {
        return x + Math.round(closeColumnOffset(pin) * scaleOf(pin));
    }

    private int baseCardHeight(PinnedRecipe pin) {
        int contentH = Math.max(groupH(pin.inputs), groupH(pin.outputs));
        return PAD + contentH + PAD;
    }

    private int cardHeight(PinnedRecipe pin) {
        return Math.max(1, Math.round(baseCardHeight(pin) * scaleOf(pin)));
    }

    private void drawCard(PoseStack pose, PinnedRecipe pin, int mouseX, int mouseY) {
        Minecraft mc = Minecraft.getInstance();
        // Zoom: everything below draws in unscaled local coordinates under
        // a scaled pose; mouse hit-tests use the inverse-mapped local mouse.
        // Item icons ignore the event pose (they render through the GL
        // modelview stack), so drawSlots re-applies this same transform
        // there.
        float s = scaleOf(pin);
        int w = baseCardWidth(pin);
        int h = baseCardHeight(pin);
        int x = 0;
        int y = 0;
        int lx = (int) Math.floor((mouseX - pin.x) / s);
        int ly = (int) Math.floor((mouseY - pin.y) / s);

        pose.pushPose();
        pose.translate(pin.x, pin.y, 0);
        pose.scale(s, s, 1f);
        RenderSystem.disableDepthTest();
        GuiComponent.fill(pose, x, y, x + w, y + h, 0xFF1E1E1E);
        GuiComponent.fill(pose, x, y, x + w, y + 1, 0xFF777777);
        GuiComponent.fill(pose, x, y + h - 1, x + w, y + h, 0xFF777777);
        GuiComponent.fill(pose, x, y, x + 1, y + h, 0xFF777777);
        GuiComponent.fill(pose, x + w - 1, y, x + w, y + h, 0xFF777777);

        // JEI-style horizontal layout, all in one row inside the card:
        // [category icon] inputs -> arrow -> outputs [x]. Each group keeps
        // the exact slot positions it had in the JEI layout.
        int inW = groupW(pin.inputs);
        int inH = groupH(pin.inputs);
        int outW = groupW(pin.outputs);
        int outH = groupH(pin.outputs);
        int contentY = y + PAD;
        int contentH = Math.max(inH, outH);
        int rowCy = contentY + contentH / 2;

        int cursorX = x + PAD;
        if (hasCategoryIcon(pin)) {
            mezz.jei.api.gui.drawable.IDrawable icon = CozyPinsRuntime.categoryFor(pin.categoryUid).getIcon();
            // Plain icon, no backing box (like machine icons floating in JEI
            // layouts), normalized to 16x16 and centered in the row.
            // Hovering it shows the process/category name above the card.
            int nativeSize = Math.max(16, Math.max(icon.getWidth(), icon.getHeight()));
            float scale = 16f / nativeSize;
            int ix = cursorX;
            int iy = rowCy - 8;
            pose.pushPose();
            pose.translate(ix, iy, 0);
            pose.scale(scale, scale, 1f);
            icon.draw(pose, 0, 0);
            pose.popPose();
            if (lx >= ix - 2 && lx < ix + ICON_W + 2
                    && ly >= iy - 2 && ly < iy + ICON_W + 2) {
                categoryHoverPin = pin;
                categoryHoverCx = pin.x + Math.round((ix + ICON_W / 2) * s);
            }
            cursorX += ICON_W + GAP;
        }

        drawSlots(pose, mc, pin, pin.inputs, cursorX, contentY + (contentH - inH) / 2, lx, ly);
        cursorX += inW + GAP;

        boolean transferable = canTransferPin(pin);
        drawArrow(pose, cursorX, transferable ? rowCy - 4 : rowCy);
        if (transferable) {
            drawTransferButton(pose, mc, cursorX, rowCy, lx, ly);
        }
        cursorX += ARROW_W + GAP;

        drawSlots(pose, mc, pin, pin.outputs, cursorX, contentY + (contentH - outH) / 2, lx, ly);
        cursorX += outW + GAP;

        // Plain close glyph at the right end of the row: no box, no tab.
        boolean closeHover = lx >= cursorX - 2 && lx < cursorX + CLOSE_COL_W + 2
                && ly >= rowCy - 10 && ly < rowCy + 10;
        pose.pushPose();
        pose.translate(cursorX + CLOSE_COL_W / 2f, rowCy, 0);
        pose.scale(1.4f, 1.4f, 1f);
        mc.font.drawShadow(pose, "x", -mc.font.width("x") / 2f, -4.5f,
                closeHover ? 0xFFFF5555 : 0xFFAAAAAA);
        pose.popPose();
        pose.popPose();
    }

    // Category name, shown only while hovering the category icon.
    private void drawCategoryLabel(PoseStack pose) {
        if (categoryHoverPin == null) return;
        mezz.jei.api.recipe.category.IRecipeCategory<?> category = CozyPinsRuntime.categoryFor(categoryHoverPin.categoryUid);
        if (category == null) return;
        Minecraft mc = Minecraft.getInstance();
        net.minecraft.network.chat.Component title = category.getTitle();
        int tw = mc.font.width(title);
        int guiW = mc.getWindow().getGuiScaledWidth();
        int lx = Math.max(2, Math.min(categoryHoverCx - tw / 2, Math.max(2, guiW - tw - 2)));
        int ly = categoryHoverPin.y - 14;
        if (ly < 2) ly = categoryHoverPin.y + cardHeight(categoryHoverPin) + 3;
        RenderSystem.disableDepthTest();
        mc.font.drawShadow(pose, title, lx, ly, 0xFFFFFFFF);
    }

    private boolean canTransferPin(PinnedRecipe pin) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return false;
        // Use the live container menu, not the screen's: JEI's recipe screen
        // keeps the crafting table menu alive underneath when you dive in
        // from it, and JEI's own transfer button works in that state too.
        return CozyPinsRuntime.canTransfer(pin, mc.player.containerMenu);
    }

    // "+" autofill button under the arrow (JEI transfer), local coords.
    // Transfer button local rect: x = arrowX - 2, y = rowCy + 2, w = ARROW_W + 4, h = 10.
    private void drawTransferButton(PoseStack pose, Minecraft mc, int arrowX, int rowCy, int lx, int ly) {
        int bx = arrowX - 2;
        int by = rowCy + 2;
        int bw = ARROW_W + 4;
        int bh = 10;
        boolean hover = lx >= bx && lx < bx + bw && ly >= by && ly < by + bh;
        RenderSystem.disableDepthTest();
        GuiComponent.fill(pose, bx, by, bx + bw, by + bh, hover ? 0xFF8A8A8A : 0xFF555555);
        String label = "+";
        mc.font.drawShadow(pose, label, bx + (bw - mc.font.width(label)) / 2f, by + 1, 0xFFFFFF);
    }

    /** Screen-space rect of the transfer button, or null when not transferable here. */
    private Rect2i transferButtonRect(PinnedRecipe pin) {
        if (!canTransferPin(pin)) return null;
        float s = scaleOf(pin);
        int leftExtra = hasCategoryIcon(pin) ? ICON_W + GAP : 0;
        int arrowLocalX = PAD + leftExtra + groupW(pin.inputs) + GAP;
        int contentH = Math.max(groupH(pin.inputs), groupH(pin.outputs));
        int rowCy = PAD + contentH / 2;
        return new Rect2i(
                pin.x + Math.round((arrowLocalX - 2) * s),
                pin.y + Math.round((rowCy + 2) * s),
                Math.max(1, Math.round((ARROW_W + 4) * s)),
                Math.max(1, Math.round(10 * s)));
    }

    private void drawArrow(PoseStack pose, int x, int cy) {
        RenderSystem.disableDepthTest();
        int color = 0xFFE8E8E8;
        // Shaft: 4px tall, ending where the head begins.
        GuiComponent.fill(pose, x, cy - 2, x + 12, cy + 2, color);
        // Head: right-pointing triangle built from pixel columns using plain
        // GUI fills (the Tesselator TRIANGLES version silently never showed).
        int headX = x + 11;
        int headLen = ARROW_W - 11;
        for (int i = 0; i < headLen; i++) {
            int half = (int) Math.round(6.0 * (headLen - 1 - i) / (headLen - 1));
            GuiComponent.fill(pose, headX + i, cy - half, headX + i + 1, cy + half + 1, color);
        }
    }

    private void drawSlots(PoseStack pose, Minecraft mc, PinnedRecipe pin, List<PinnedRecipe.Slot> slots, int gx, int gy, int mouseX, int mouseY) {
        for (PinnedRecipe.Slot slot : slots) {
            int cx = gx + slot.x;
            int cy = gy + slot.y;
            RenderSystem.disableDepthTest();
            GuiComponent.fill(pose, cx, cy, cx + SLOT, cy + SLOT, 0xFF8B8B8B);
            GuiComponent.fill(pose, cx + 1, cy + 1, cx + SLOT - 1, cy + SLOT - 1, 0xFF373737);
            if (slot.isFluid()) {
                int tint = net.minecraftforge.client.extensions.common.IClientFluidTypeExtensions
                        .of(slot.fluid.getFluid()).getTintColor(slot.fluid);
                GuiComponent.fill(pose, cx + 1, cy + 1, cx + SLOT - 1, cy + SLOT - 1, tint | 0xFF000000);
            } else {
                // Item icons ignore the event pose and render through the GL
                // modelview stack: apply the card's zoom there too, in local
                // coordinates, then restore.
                float s = scaleOf(pin);
                var mv = RenderSystem.getModelViewStack();
                mv.pushPose();
                mv.translate(pin.x, pin.y, 0);
                mv.scale(s, s, 1f);
                RenderSystem.applyModelViewMatrix();
                mc.getItemRenderer().renderGuiItem(slot.stack, cx + 1, cy + 1);
                mc.getItemRenderer().renderGuiItemDecorations(mc.font, slot.stack, cx + 1, cy + 1);
                mv.popPose();
                RenderSystem.applyModelViewMatrix();
            }
            if (mouseX >= cx && mouseX < cx + SLOT && mouseY >= cy && mouseY < cy + SLOT) {
                // EMPTY sentinel for fluids: tooltip shows, R/U stays item-only.
                hoveredStack = slot.isFluid() ? ItemStack.EMPTY : slot.stack;
                hoveredSlot = slot;
                GuiComponent.fill(pose, cx, cy, cx + SLOT, cy + SLOT, 0x40FFFFFF);
            }
        }
        // Amount labels last (on top of hover wash), inside the fluid cell
        // at its bottom edge, scaled down so e.g. "437mB" fits the 18px slot.
        for (PinnedRecipe.Slot slot : slots) {
            if (!slot.isFluid()) continue;
            String amt = formatFluidAmount(slot.fluid.getAmount());
            int tw = mc.font.width(amt);
            RenderSystem.disableDepthTest();
            pose.pushPose();
            pose.translate(gx + slot.x + SLOT / 2f, gy + slot.y + SLOT - 1f, 0);
            pose.scale(0.7f, 0.7f, 1f);
            mc.font.drawShadow(pose, amt, -tw / 2f, -9f, 0xFFFFFFFF);
            pose.popPose();
        }
    }

    private static String formatFluidAmount(int amount) {
        if (amount >= 1000 && amount % 1000 == 0) return (amount / 1000) + "B";
        return amount + "mB";
    }

    private void drawTooltip(PoseStack pose, com.eastrane.cozypins.pin.PinnedRecipe.Slot slot, int mouseX, int mouseY) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.font == null || slot == null) return;
        // Prefer the exact tooltip JEI assembled for this slot at capture
        // time (item lines plus slot extras like Create's chance % and,
        // under advanced tooltips, the recipe id). Older pins without a
        // stored tooltip fall back to the plain stack tooltip.
        java.util.List<net.minecraft.network.chat.Component> rawLines = slot.tooltip;
        if (rawLines == null || rawLines.isEmpty()) {
            if (slot.isFluid()) {
                rawLines = java.util.List.of(
                        slot.fluid.getDisplayName(),
                        net.minecraft.network.chat.Component.literal(slot.fluid.getAmount() + " mB"));
            } else {
                var flag = mc.options.advancedItemTooltips
                        ? net.minecraft.world.item.TooltipFlag.Default.ADVANCED
                        : net.minecraft.world.item.TooltipFlag.Default.NORMAL;
                rawLines = slot.stack.getTooltipLines(mc.player, flag);
            }
        }
        if (rawLines.isEmpty()) return;
        // Wrap long lines like a normal tooltip does -- raw tooltip lines
        // for lore-heavy items would otherwise stretch the box off-screen.
        java.util.List<net.minecraft.util.FormattedCharSequence> lines = new java.util.ArrayList<>();
        for (var line : rawLines) {
            var pieces = mc.font.split(line, 165);
            if (pieces.isEmpty()) {
                lines.add(net.minecraft.util.FormattedCharSequence.EMPTY);
            } else {
                lines.addAll(pieces);
            }
        }
        int w = 0;
        for (var seq : lines) {
            w = Math.max(w, mc.font.width(seq));
        }
        w += 8;
        int h = lines.size() * 10 + 6;
        // Vanilla tooltip padding: text inset 4px from the outer border on
        // top/left/right/bottom (border is the outer 1px).
        int textX = 4;
        int textY = 4;
        int x = mouseX + 12;
        int y = mouseY - 12;
        if (mc.screen != null) {
            if (x + w > mc.screen.width) x = mouseX - 12 - w;
            if (y + h > mc.screen.height) y = mc.screen.height - h - 6;
            y = Math.max(0, y);
            x = Math.max(0, x);
        }
        // vanilla tooltip frame: 1px gradient border (bright #5000FF at
        // top-left fading to #2800FF at bottom-right) over a near-black
        // fill. Opaque fill (not vanilla's 0xF0100010) so bright icons
        // behind the box do not bleed through.
        RenderSystem.disableDepthTest();
        GuiComponent.fill(pose, x + 1, y + 1, x + w - 1, y + h - 1, 0xFF100010);
        fillGradient(pose, x + 1, y, x + w - 1, y + 1, 0xFF5000FF, 0xFF2800FF);
        fillGradient(pose, x + 1, y + h - 1, x + w - 1, y + h, 0xFF2800FF, 0xFF5000FF);
        fillGradient(pose, x, y + 1, x + 1, y + h - 1, 0xFF5000FF, 0xFF2800FF);
        fillGradient(pose, x + w - 1, y + 1, x + w, y + h - 1, 0xFF2800FF, 0xFF5000FF);
        // Draw text through an immediate buffer source and flush it now:
        // font.drawShadow batches into the shared BufferSource, which only
        // flushes at frame end -- after depth test is restored -- leaving
        // our slot icons resolving over the tooltip as black silhouettes.
        var immediate = net.minecraft.client.renderer.MultiBufferSource.immediate(
                com.mojang.blaze3d.vertex.Tesselator.getInstance().getBuilder());
        for (int i = 0; i < lines.size(); i++) {
            mc.font.drawInBatch(lines.get(i), x + textX, y + textY + i * 10, 0xFFFFFFFF,
                    true, pose.last().pose(), immediate,
                    false, 0, 15728880);
        }
        immediate.endBatch();
    }

    // Vertical gradient quad, same construction as GuiComponent's
    // (protected) fillGradient: top edge color1, bottom edge color2.
    private static void fillGradient(PoseStack pose, int x1, int y1, int x2, int y2, int c1, int c2) {
        var m = pose.last().pose();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(net.minecraft.client.renderer.GameRenderer::getPositionColorShader);
        var bb = com.mojang.blaze3d.vertex.Tesselator.getInstance().getBuilder();
        bb.begin(com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS,
                com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_COLOR);
        bb.vertex(m, x2, y1, 0).color(c1);
        bb.vertex(m, x1, y1, 0).color(c1);
        bb.vertex(m, x1, y2, 0).color(c2);
        bb.vertex(m, x2, y2, 0).color(c2);
        com.mojang.blaze3d.vertex.Tesselator.getInstance().end();
        RenderSystem.enableDepthTest();
        RenderSystem.disableBlend();
    }

    // ---------- mouse ----------

    @SubscribeEvent
    public void onMousePressed(ScreenEvent.MouseButtonPressed.Pre event) {
        int button = event.getButton();
        if (button != 0 && button != 1) return;
        Screen screen = event.getScreen();
        int mx = (int) event.getMouseX();
        int my = (int) event.getMouseY();

        if (RecipeCapture.isJeiRecipesScreen(screen)) {
            // Fresh scan on click: navigation may have just changed the layouts.
            List<RecipeCapture.CapturedLayout> layouts = RecipeCapture.scan(screen);
            for (RecipeCapture.CapturedLayout captured : layouts) {
                Rect2i btn = pinButtonRect(captured.borderRect);
                if (button == 0 && mx >= btn.getX() && mx < btn.getX() + btn.getWidth()
                        && my >= btn.getY() && my < btn.getY() + btn.getHeight()) {
                    int offset = (PinStore.pins().size() % 6) * 14;
                    PinnedRecipe pin = RecipeCapture.toPin(captured, 10 + offset, 60 + offset);
                    if (!pin.inputs.isEmpty() || !pin.outputs.isEmpty()) {
                        if (!PinStore.pins().contains(pin)) {
                            PinStore.pins().add(pin);
                            PinStore.save();
                        }
                    }
                    event.setCanceled(true);
                    return;
                }
            }
            // fall through: cards are visible in JEI screens too
        }

        if (screen instanceof AbstractContainerScreen || RecipeCapture.isJeiRecipesScreen(screen)) {
            if (tryCardPress(mx, my, button)) {
                event.setCanceled(true);
            }
        }
    }

    /** Slot under a screen-space point, or null. Mirrors drawCard layout. */
    private PinnedRecipe.Slot slotAt(PinnedRecipe pin, int mx, int my) {
        float s = scaleOf(pin);
        int lx = (int) Math.floor((mx - pin.x) / s);
        int ly = (int) Math.floor((my - pin.y) / s);
        int inH = groupH(pin.inputs);
        int outH = groupH(pin.outputs);
        int contentH = Math.max(inH, outH);
        int leftExtra = hasCategoryIcon(pin) ? ICON_W + GAP : 0;
        int inGx = PAD + leftExtra;
        int inGy = PAD + (contentH - inH) / 2;
        PinnedRecipe.Slot hit = slotIn(pin.inputs, inGx, inGy, lx, ly);
        if (hit != null) return hit;
        int outGx = PAD + leftExtra + groupW(pin.inputs) + GAP + ARROW_W + GAP;
        int outGy = PAD + (contentH - outH) / 2;
        return slotIn(pin.outputs, outGx, outGy, lx, ly);
    }

    private PinnedRecipe.Slot slotIn(List<PinnedRecipe.Slot> slots, int gx, int gy, int lx, int ly) {
        for (PinnedRecipe.Slot slot : slots) {
            int cx = gx + slot.x;
            int cy = gy + slot.y;
            if (lx >= cx && lx < cx + SLOT && ly >= cy && ly < cy + SLOT) return slot;
        }
        return null;
    }

    private boolean tryCardPress(int mx, int my, int button) {
        List<PinnedRecipe> pins = PinStore.pins();
        for (int i = pins.size() - 1; i >= 0; i--) {
            PinnedRecipe pin = pins.get(i);
            int w = cardWidth(pin);
            int h = cardHeight(pin);
            // close glyph column at the right end of the row
            int ccx = closeColumnX(pin, pin.x);
            int cy = pin.y + h / 2;
            int half = Math.max(8, Math.round(10 * scaleOf(pin)));
            if (button == 0 && mx >= ccx - 2 && mx < ccx + CLOSE_COL_W + 2
                    && my >= cy - half && my < cy + half) {
                pins.remove(i);
                PinStore.save();
                return true;
            }
            Rect2i tbtn = transferButtonRect(pin);
            if (button == 0 && tbtn != null && mx >= tbtn.getX() && mx < tbtn.getX() + tbtn.getWidth()
                    && my >= tbtn.getY() && my < tbtn.getY() + tbtn.getHeight()) {
                Minecraft mc = Minecraft.getInstance();
                if (mc.player != null) {
                    boolean ok = CozyPinsRuntime.doTransfer(pin, mc.player.containerMenu, mc.player, Screen.hasShiftDown());
                    // Mirror JEI's own button: after a successful transfer from
                    // the recipe screen, jump back to the container screen.
                    if (ok && RecipeCapture.isJeiRecipesScreen(mc.screen)
                            && lastContainerScreen != null
                            && lastContainerScreen.getMenu() == mc.player.containerMenu) {
                        mc.setScreen(lastContainerScreen);
                    }
                }
                return true;
            }
            // Slot press = JEI click analogy: left = recipes (R), right =
            // uses (U). Fires on press; slot presses never start a drag.
            // Fluids have no item focus: consume the click, no action.
            PinnedRecipe.Slot hit = slotAt(pin, mx, my);
            if (hit != null) {
                if (!hit.isFluid() && hit.stack != null && !hit.stack.isEmpty()) {
                    if (button == 0) {
                        CozyPinsRuntime.showRecipes(hit.stack);
                    } else {
                        CozyPinsRuntime.showUses(hit.stack);
                    }
                }
                return true;
            }
            if (button == 0 && mx >= pin.x && mx < pin.x + w && my >= pin.y && my < pin.y + h) {
                dragging = pin;
                dragOffX = mx - pin.x;
                dragOffY = my - pin.y;
                return true;
            }
        }
        return false;
    }

    @SubscribeEvent
    public void onMouseDragged(ScreenEvent.MouseDragged.Pre event) {
        if (dragging == null) return;
        dragging.x = (int) event.getMouseX() - dragOffX;
        dragging.y = (int) event.getMouseY() - dragOffY;
        event.setCanceled(true);
    }

    @SubscribeEvent
    public void onMouseReleased(ScreenEvent.MouseButtonReleased.Pre event) {
        if (dragging != null && event.getButton() == 0) {
            dragging = null;
            PinStore.save();
            event.setCanceled(true);
        }
    }

    // ---------- scroll to zoom (per pin, persisted) ----------

    @SubscribeEvent
    public void onMouseScrolled(ScreenEvent.MouseScrolled.Pre event) {
        Screen screen = event.getScreen();
        if (!(screen instanceof AbstractContainerScreen || RecipeCapture.isJeiRecipesScreen(screen))) return;
        int mx = (int) event.getMouseX();
        int my = (int) event.getMouseY();
        List<PinnedRecipe> pins = PinStore.pins();
        for (int i = pins.size() - 1; i >= 0; i--) {
            PinnedRecipe pin = pins.get(i);
            int w = cardWidth(pin);
            int h = cardHeight(pin);
            if (mx >= pin.x && mx < pin.x + w && my >= pin.y && my < pin.y + h) {
                float ns = scaleOf(pin) + (float) (event.getScrollDelta() * 0.1);
                ns = Math.max(0.4f, Math.min(3.0f, ns));
                ns = Math.round(ns * 100f) / 100f;
                if (ns != scaleOf(pin)) {
                    pin.scale = ns;
                    PinStore.save();
                }
                event.setCanceled(true);
                return;
            }
        }
    }

    // ---------- R/U hotkeys (JEI's own keybinds) ----------

    @SubscribeEvent
    public void onKey(InputEvent.Key event) {
        if (event.getAction() != 1) return;
        Minecraft mc = Minecraft.getInstance();
        boolean container = mc.screen instanceof AbstractContainerScreen;
        boolean jeiScreen = RecipeCapture.isJeiRecipesScreen(mc.screen);
        if ((!container && !jeiScreen) || mc.player == null) return;
        if (hoveredStack == null || hoveredStack.isEmpty()) return;
        int key = event.getKey();
        int scan = event.getScanCode();
        if (CozyPinsRuntime.matchesShowRecipe(key, scan)) {
            CozyPinsRuntime.showRecipes(hoveredStack);
            event.setCanceled(true);
        } else if (CozyPinsRuntime.matchesShowUses(key, scan)) {
            CozyPinsRuntime.showUses(hoveredStack);
            event.setCanceled(true);
        }
    }
}
