package com.example.jukebox.client;

import com.example.jukebox.Payloads;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

public final class YtScreen extends Screen {
    private final BlockPos pos;
    private EditBox urlBox;

    public YtScreen(BlockPos pos) {
        super(Component.literal("YouTube Note Block"));
        this.pos = pos;
    }

    @Override
    protected void init() {
        int w = Math.min(300, width - 20);
        int x = (width - w) / 2;
        int y = height / 2 - 30;

        urlBox = new EditBox(font, x, y, w, 20, Component.literal("URL"));
        urlBox.setMaxLength(256);
        urlBox.setHint(Component.literal("https://www.youtube.com/watch?v=..."));
        addRenderableWidget(urlBox);
        setInitialFocus(urlBox);

        addRenderableWidget(Button.builder(Component.literal("Воспроизвести"), b -> play())
                .bounds(x, y + 28, w / 2 - 2, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Остановить"),
                        b -> ClientPlayNetworking.send(new Payloads.StopRequest(pos)))
                .bounds(x + w / 2 + 2, y + 28, w / 2 - 2, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Закрыть"), b -> onClose())
                .bounds(x, y + 54, w, 20).build());
    }

    private void play() {
        String u = urlBox.getValue().trim();
        if (!u.isEmpty()) ClientPlayNetworking.send(new Payloads.PlayRequest(pos, u));
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if ((key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) && urlBox.isFocused()) {
            play();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        g.drawCenteredString(font, title, width / 2, height / 2 - 52, 0xFFFFFF);
        String status = font.plainSubstrByWidth(YtClient.status(pos).getString(), width - 20);
        g.drawCenteredString(font, status, width / 2, height / 2 + 52, 0xA0A0A0);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
