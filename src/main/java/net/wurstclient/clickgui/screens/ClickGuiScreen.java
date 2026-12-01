/*
 * Copyright (c) 2014-2026 Wurst-Imperium and contributors.
 *
 * This source code is subject to the terms of the GNU General Public
 * License, version 3. If a copy of the GPL was not distributed with this
 * file, You can obtain one at: https://www.gnu.org/licenses/gpl-3.0.txt
 */
package net.wurstclient.clickgui.screens;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.ResourceLocation;
import net.wurstclient.clickgui.ClickGui;

public final class ClickGuiScreen extends Screen
{
	private static final ResourceLocation WURST_LOGO_TEXTURE =
		ResourceLocation.fromNamespaceAndPath("wurst", "wurstlite.png");
	
	private final ClickGui gui;
	
	public ClickGuiScreen(ClickGui gui)
	{
		super(net.minecraft.network.chat.Component.literal(""));
		this.gui = gui;
		this.gui.onOpen();
	}
	
	@Override
	protected void init()
	{
		super.init();
		if(net.wurstclient.WurstClient.INSTANCE.getHax().clickGuiHack
			.areAnimationsEnabled())
			gui.applyFixedLayout();
	}
	
	@Override
	public boolean isPauseScreen()
	{
		return false;
	}
	
	@Override
	public void render(GuiGraphics context, int mouseX, int mouseY,
		float partialTicks)
	{
		float progress = gui.getAnimationProgress();
		int bgAlpha = Math.round(0x75 * progress);
		if(bgAlpha > 0)
			context.fill(0, 0, this.width, this.height, bgAlpha << 24);
		
		gui.render(context, mouseX, mouseY, partialTicks);
		
		net.minecraft.client.gui.Font tr = this.minecraft.font;
		int textTargetY = this.height - tr.lineHeight - 5;
		int textOffsetY = Math.round((tr.lineHeight + 11) * (1.0F - progress));
		context.drawString(tr,
			"Wurst Client by Alexander01998 - Wurst Lite by alfredsaveron", 5,
			textTargetY + textOffsetY, 0x80FFFFFF, false);
		
		if(net.wurstclient.WurstClient.INSTANCE.getOtfs().wurstLogoOtf
			.isShowInGui())
		{
			int logoWidth = 115;
			int logoHeight = 71;
			int x = this.width - logoWidth - 5;
			int logoTargetY = this.height - logoHeight - 5;
			int logoOffsetY = Math.round((logoHeight + 11) * (1.0F - progress));
			context.blit(WURST_LOGO_TEXTURE, x, logoTargetY + logoOffsetY,
				logoWidth, logoHeight, 0.0F, 0.0F, 574, 356, 574, 356);
		}
		
		gui.renderConfirmationModal(context, mouseX, mouseY);
	}
	
	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers)
	{
		if(gui.isConfirmModalOpen())
		{
			if(keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE)
				gui.cancelEnableAnimations();
			else if(keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER
				|| keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_KP_ENTER)
				gui.acceptEnableAnimations();
			return true;
		}
		
		if(net.wurstclient.clickgui.components.FeatureBindButton.currentlyBinding != null)
		{
			net.wurstclient.clickgui.components.FeatureBindButton.currentlyBinding
				.onKeyCaptured(keyCode, scanCode);
			return true;
		}
		
		if(keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_BACKSPACE)
		{
			String current = gui.getSearchQuery();
			if(!current.isEmpty())
				gui.setSearchQuery(current.substring(0, current.length() - 1));
			return true;
		}
		return super.keyPressed(keyCode, scanCode, modifiers);
	}
	
	@Override
	public boolean charTyped(char chr, int modifiers)
	{
		if(gui.isConfirmModalOpen())
			return true;
		
		if(net.wurstclient.clickgui.components.FeatureBindButton.currentlyBinding != null)
			return true;
		
		if(chr >= 32 && chr != 127)
		{
			gui.setSearchQuery(gui.getSearchQuery() + chr);
			return true;
		}
		return super.charTyped(chr, modifiers);
	}
	
	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int mouseButton)
	{
		gui.handleMouseClick((int)mouseX, (int)mouseY, mouseButton);
		return super.mouseClicked(mouseX, mouseY, mouseButton);
	}
	
	@Override
	public boolean mouseReleased(double mouseX, double mouseY, int mouseButton)
	{
		gui.handleMouseRelease(mouseX, mouseY, mouseButton);
		return super.mouseReleased(mouseX, mouseY, mouseButton);
	}
	
	@Override
	public boolean mouseScrolled(double mouseX, double mouseY,
		double horizontalAmount, double verticalAmount)
	{
		gui.handleMouseScroll(mouseX, mouseY, verticalAmount);
		return super.mouseScrolled(mouseX, mouseY, horizontalAmount,
			verticalAmount);
	}
}
