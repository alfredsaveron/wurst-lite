/*
 * Copyright (c) 2014-2026 Wurst-Imperium and contributors.
 *
 * This source code is subject to the terms of the GNU General Public
 * License, version 3. If a copy of the GPL was not distributed with this
 * file, You can obtain one at: https://www.gnu.org/licenses/gpl-3.0.txt
 */
package net.wurstclient.clickgui;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Objects;
import java.util.stream.Stream;

import org.lwjgl.glfw.GLFW;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.wurstclient.Category;
import net.wurstclient.Feature;
import net.wurstclient.WurstClient;
import net.wurstclient.clickgui.components.FeatureButton;
import net.wurstclient.hacks.ClickGuiHack;
import net.wurstclient.settings.Setting;
import net.wurstclient.util.ChatUtils;
import net.wurstclient.util.RenderUtils;
import net.wurstclient.util.json.JsonUtils;

public final class ClickGui
{
	public static net.minecraft.network.chat.Component modern(String text)
	{
		return net.minecraft.network.chat.Component.literal(text);
	}
	
	private static final WurstClient WURST = WurstClient.INSTANCE;
	private static final Minecraft MC = WurstClient.MC;
	private static final float ANIM_DURATION_MS = 420.0F;
	private static final int MODAL_WIDTH = 260;
	private static final int MODAL_HEIGHT = 96;
	
	private final ArrayList<Window> windows = new ArrayList<>();
	private final ArrayList<Window> categoryWindows = new ArrayList<>();
	private final ArrayList<Popup> popups = new ArrayList<>();
	private final Path windowsFile;
	private Window mainSettingsWindow;
	
	private long animStartTimeNs;
	private boolean confirmModalOpen;
	
	private float[] bgColor = new float[3];
	private float[] acColor = new float[3];
	private int txtColor;
	private float opacity;
	private float ttOpacity;
	
	private String tooltip = "";
	
	private boolean leftMouseButtonPressed;
	
	private String searchQuery = "";
	
	public String getSearchQuery()
	{
		return searchQuery;
	}
	
	public void setSearchQuery(String searchQuery)
	{
		this.searchQuery = searchQuery;
	}
	
	public ClickGui(Path windowsFile)
	{
		this.windowsFile = windowsFile;
	}
	
	public void init()
	{
		updateColors();
		
		LinkedHashMap<Category, Window> windowMap = new LinkedHashMap<>();
		for(Category category : Category.values())
			windowMap.put(category, new Window(category.getName()));
		
		ArrayList<Feature> features = new ArrayList<>();
		features.addAll(WURST.getHax().getAllHax());
		features.addAll(WURST.getCmds().getAllCmds());
		features.addAll(WURST.getOtfs().getAllOtfs());
		for(Feature f : features)
			if(f.getCategory() != null)
				windowMap.get(f.getCategory()).add(new FeatureButton(f));
			
		ArrayList<Window> sortedWindows = new ArrayList<>(windowMap.values());
		sortedWindows.sort((a, b) -> b.countChildren() - a.countChildren());
		windows.addAll(sortedWindows);
		categoryWindows.clear();
		categoryWindows.addAll(sortedWindows);
		
		Window uiSettings = new Window("Settings");
		mainSettingsWindow = uiSettings;
		uiSettings.add(new FeatureButton(WURST.getOtfs().wurstLogoOtf));
		uiSettings.add(new FeatureButton(WURST.getOtfs().searchOtf));
		uiSettings.add(new FeatureButton(WURST.getOtfs().hackListOtf));
		uiSettings.add(new FeatureButton(WURST.getHax().viewmodelHack));
		uiSettings.add(new FeatureButton(WURST.getHax().invWalkHack));
		uiSettings.add(new FeatureButton(WURST.getHax().panicHack));
		uiSettings.add(new FeatureButton(WURST.getHax().portalGuiHack));
		uiSettings.add(new FeatureButton(WURST.getOtfs().resetKeybindsOtf));
		ClickGuiHack clickGuiHack = WURST.getHax().clickGuiHack;
		Stream<Setting> settings = clickGuiHack.getSettings().values().stream();
		settings.map(Setting::getComponent).forEach(c -> uiSettings.add(c));
		windows.add(uiSettings);
		
		for(Window window : windows)
			window.setMinimized(false);
		
		int scaledWidth = MC.getWindow().getGuiScaledWidth();
		int maxWindowWidth = 100;
		for(Window window : windows)
		{
			if(window.getTitle().equalsIgnoreCase("Render"))
			{
				window.pack();
				maxWindowWidth = window.getWidth();
				break;
			}
		}
		
		int colWidth = maxWindowWidth + 5;
		int numCols =
			Math.max(1, (scaledWidth - maxWindowWidth - 10) / colWidth);
		int[] colY = new int[numCols];
		java.util.Arrays.fill(colY, 5);
		
		for(Window window : windows)
		{
			if(window.isInvisible())
				continue;
			
			window.pack();
			
			if(window.getTitle().equals("Settings"))
			{
				window.setX(scaledWidth - window.getWidth() - 5);
				window.setY(5);
				continue;
			}
			
			window.setWidth(maxWindowWidth);
			window.setMaxHeight(getWindowMaxHeight(window));
			window.validate();
			
			int col = 0;
			for(int i = 1; i < numCols; i++)
			{
				if(colY[i] < colY[col])
					col = i;
			}
			
			window.setX(5 + col * colWidth);
			window.setY(colY[col]);
			colY[col] += window.getHeight() + 5;
		}
		
		JsonObject json;
		try(BufferedReader reader = Files.newBufferedReader(windowsFile))
		{
			json = JsonParser.parseReader(reader).getAsJsonObject();
			
		}catch(NoSuchFileException e)
		{
			saveWindows();
			return;
			
		}catch(Exception e)
		{
			System.out.println("Failed to load " + windowsFile.getFileName());
			e.printStackTrace();
			
			saveWindows();
			return;
		}
		
		for(Window window : windows)
		{
			JsonElement jsonWindow = json.get(window.getTitle());
			if(jsonWindow == null || !jsonWindow.isJsonObject())
				continue;
			
			JsonElement jsonX = jsonWindow.getAsJsonObject().get("x");
			if(jsonX != null && jsonX.isJsonPrimitive()
				&& jsonX.getAsJsonPrimitive().isNumber())
				window.setX(jsonX.getAsInt());
			
			JsonElement jsonY = jsonWindow.getAsJsonObject().get("y");
			if(jsonY != null && jsonY.isJsonPrimitive()
				&& jsonY.getAsJsonPrimitive().isNumber())
				window.setY(jsonY.getAsInt());
			
			JsonElement jsonMinimized =
				jsonWindow.getAsJsonObject().get("minimized");
			if(jsonMinimized != null && jsonMinimized.isJsonPrimitive()
				&& jsonMinimized.getAsJsonPrimitive().isBoolean())
				window.setMinimized(jsonMinimized.getAsBoolean());
			else
				window.setMinimized(false);
			
			JsonElement jsonPinned = jsonWindow.getAsJsonObject().get("pinned");
			if(jsonPinned != null && jsonPinned.isJsonPrimitive()
				&& jsonPinned.getAsJsonPrimitive().isBoolean())
				window.setPinned(jsonPinned.getAsBoolean());
		}
		
		for(Window window : windows)
		{
			if(window.isInvisible())
				continue;
			if(!window.getTitle().equals("Settings"))
				window.setWidth(maxWindowWidth);
			window.setMaxHeight(getWindowMaxHeight(window));
			window.validate();
		}
		
		if(WURST.getHax().clickGuiHack.areAnimationsEnabled())
			applyFixedLayout();
		
		saveWindows();
	}
	
	public void onOpen()
	{
		confirmModalOpen = false;
		if(WURST.getHax().clickGuiHack.areAnimationsEnabled())
		{
			applyFixedLayout();
			animStartTimeNs = System.nanoTime();
		}
	}
	
	public void requestEnableAnimations()
	{
		confirmModalOpen = true;
	}
	
	public boolean isConfirmModalOpen()
	{
		return confirmModalOpen;
	}
	
	public void cancelEnableAnimations()
	{
		confirmModalOpen = false;
	}
	
	public void acceptEnableAnimations()
	{
		confirmModalOpen = false;
		WURST.getHax().clickGuiHack.confirmEnableAnimations();
		lockWindowsToDefaultLayout();
		animStartTimeNs = System.nanoTime();
	}
	
	public void lockWindowsToDefaultLayout()
	{
		for(Window window : windows)
			if(window.isDragging())
				window.stopDragging();
			
		applyFixedLayout();
		saveWindows();
	}
	
	public void applyFixedLayout()
	{
		int scaledWidth = MC.getWindow().getGuiScaledWidth();
		int maxWindowWidth = 100;
		for(Window window : categoryWindows)
		{
			if(window.getTitle().equalsIgnoreCase("Render"))
			{
				window.pack();
				maxWindowWidth = window.getWidth();
				break;
			}
		}
		
		int settingsWidth = maxWindowWidth;
		if(mainSettingsWindow != null)
		{
			mainSettingsWindow.pack();
			settingsWidth = mainSettingsWindow.getWidth();
			mainSettingsWindow.setX(scaledWidth - settingsWidth - 5);
			mainSettingsWindow.setY(5);
		}
		
		int colWidth = maxWindowWidth + 5;
		int numCols =
			Math.max(1, (scaledWidth - settingsWidth - 10) / colWidth);
		int[] colY = new int[numCols];
		java.util.Arrays.fill(colY, 5);
		
		for(Window window : categoryWindows)
		{
			if(window.isInvisible())
				continue;
			
			window.setWidth(maxWindowWidth);
			window.setMaxHeight(getWindowMaxHeight(window));
			window.validate();
			
			int col = 0;
			for(int i = 1; i < numCols; i++)
				if(colY[i] < colY[col])
					col = i;
				
			window.setX(5 + col * colWidth);
			window.setY(colY[col]);
			int h = window.isMinimized() ? 13 : window.getHeight();
			colY[col] += h + 5;
		}
	}
	
	public float getAnimationProgress()
	{
		if(!WURST.getHax().clickGuiHack.areAnimationsEnabled()
			|| animStartTimeNs == 0L)
			return 1.0F;
		
		float elapsed = (System.nanoTime() - animStartTimeNs) / 1_000_000.0F;
		if(elapsed >= ANIM_DURATION_MS)
			return 1.0F;
		if(elapsed <= 0.0F)
			return 0.0F;
		
		float t = elapsed / ANIM_DURATION_MS;
		float inv = 1.0F - t;
		return 1.0F - inv * inv * inv;
	}
	
	private int getWindowAnimOffsetY(Window window)
	{
		if(window instanceof SettingsWindow)
			return 0;
		
		float progress = getAnimationProgress();
		if(progress >= 1.0F)
			return 0;
		
		int visHeight = window.isMinimized() ? 13 : window.getHeight();
		int travel = window.getY() + visHeight + 6;
		return -Math.round(travel * (1.0F - progress));
	}
	
	private int getWindowPriority(Window w)
	{
		for(Category c : Category.values())
		{
			if(c.getName().equals(w.getTitle()))
				return 100 + w.countChildren();
		}
		if(w.getTitle().equals("Settings"))
			return 50;
		return 10;
	}
	
	public void resetGui()
	{
		windows.sort((w1, w2) -> Integer.compare(getWindowPriority(w2),
			getWindowPriority(w1)));
		
		int scaledWidth = MC.getWindow().getGuiScaledWidth();
		int maxWindowWidth = 100;
		for(Window window : windows)
		{
			if(window.getTitle().equalsIgnoreCase("Render"))
			{
				window.pack();
				maxWindowWidth = window.getWidth();
				break;
			}
		}
		
		int colWidth = maxWindowWidth + 5;
		int numCols = Math.max(1, (scaledWidth - 5) / colWidth);
		int[] colY = new int[numCols];
		java.util.Arrays.fill(colY, 5);
		
		net.wurstclient.util.ChatUtils.message("--- Reset GUI ---");
		net.wurstclient.util.ChatUtils
			.message("numCols=" + numCols + ", scaledWidth=" + scaledWidth
				+ ", maxWindowWidth=" + maxWindowWidth);
		
		for(Window window : windows)
		{
			if(window.isClosable() || window.isInvisible())
				continue;
			
			window.setMinimized(false);
			window.pack();
			
			if(window.getTitle().equals("Settings"))
			{
				window.setX(scaledWidth - window.getWidth() - 5);
				window.setY(5);
				net.wurstclient.util.ChatUtils.message("Settings Window -> X="
					+ window.getX() + ", Y=" + window.getY());
				continue;
			}
			
			window.setWidth(maxWindowWidth);
			window.setMaxHeight(getWindowMaxHeight(window));
			window.validate();
			
			int col = 0;
			for(int i = 1; i < numCols; i++)
			{
				if(colY[i] < colY[col])
					col = i;
			}
			
			window.setX(5 + col * colWidth);
			window.setY(colY[col]);
			colY[col] += window.getHeight() + 5;
			net.wurstclient.util.ChatUtils
				.message(window.getTitle() + " -> X=" + window.getX() + ", Y="
					+ window.getY() + ", H=" + window.getHeight());
		}
		saveWindows();
	}
	
	private void saveWindows()
	{
		JsonObject json = new JsonObject();
		
		for(Window window : windows)
		{
			if(window.isClosable())
				continue;
			
			JsonObject jsonWindow = new JsonObject();
			jsonWindow.addProperty("x", window.getActualX());
			jsonWindow.addProperty("y", window.getActualY());
			jsonWindow.addProperty("minimized", window.isMinimized());
			jsonWindow.addProperty("pinned", window.isPinned());
			json.add(window.getTitle(), jsonWindow);
		}
		
		try(BufferedWriter writer = Files.newBufferedWriter(windowsFile))
		{
			JsonUtils.PRETTY_GSON.toJson(json, writer);
			
		}catch(IOException e)
		{
			System.out.println("Failed to save " + windowsFile.getFileName());
			e.printStackTrace();
		}
	}
	
	public void handleMouseClick(int mouseX, int mouseY, int mouseButton)
	{
		if(confirmModalOpen)
		{
			handleConfirmModalClick(mouseX, mouseY, mouseButton);
			return;
		}
		
		if(mouseButton == GLFW.GLFW_MOUSE_BUTTON_LEFT)
			leftMouseButtonPressed = true;
		
		boolean popupClicked =
			handlePopupMouseClick(mouseX, mouseY, mouseButton);
		
		if(!popupClicked)
			handleWindowMouseClick(mouseX, mouseY, mouseButton);
		
		for(Popup popup : popups)
			if(popup.getOwner().getParent() != null
				&& popup.getOwner().getParent().isClosing())
				popup.close();
			
		windows.removeIf(Window::isClosing);
		popups.removeIf(Popup::isClosing);
	}
	
	private void handleConfirmModalClick(int mouseX, int mouseY,
		int mouseButton)
	{
		if(mouseButton != GLFW.GLFW_MOUSE_BUTTON_LEFT || MC.screen == null)
			return;
		
		int sw = MC.screen.width;
		int sh = MC.screen.height;
		int mx1 = (sw - MODAL_WIDTH) / 2;
		int my1 = (sh - MODAL_HEIGHT) / 2;
		int mx2 = mx1 + MODAL_WIDTH;
		int my2 = my1 + MODAL_HEIGHT;
		
		int btnW = 84;
		int gap = 10;
		int enableX1 = mx1 + (MODAL_WIDTH - (btnW * 2 + gap)) / 2;
		int enableX2 = enableX1 + btnW;
		int cancelX1 = enableX2 + gap;
		int cancelX2 = cancelX1 + btnW;
		int btnY1 = my2 - 22;
		int btnY2 = my2 - 6;
		
		if(mouseX >= enableX1 && mouseX < enableX2 && mouseY >= btnY1
			&& mouseY < btnY2)
		{
			acceptEnableAnimations();
			return;
		}
		
		if((mouseX >= cancelX1 && mouseX < cancelX2 && mouseY >= btnY1
			&& mouseY < btnY2) || mouseX < mx1 || mouseX >= mx2 || mouseY < my1
			|| mouseY >= my2)
			cancelEnableAnimations();
	}
	
	public void handleMouseRelease(double mouseX, double mouseY,
		int mouseButton)
	{
		if(mouseButton == GLFW.GLFW_MOUSE_BUTTON_LEFT)
			leftMouseButtonPressed = false;
	}
	
	public void handleMouseScroll(double mouseX, double mouseY, double delta)
	{
		if(confirmModalOpen)
			return;
		
		int dWheel = (int)delta * 4;
		if(dWheel == 0)
			return;
		
		for(int i = windows.size() - 1; i >= 0; i--)
		{
			Window window = windows.get(i);
			
			if(!window.isScrollingEnabled() || window.isMinimized()
				|| window.isInvisible())
				continue;
			
			int wy = window.getY() + getWindowAnimOffsetY(window);
			if(mouseX < window.getX() || mouseY < wy + 13)
				continue;
			if(mouseX >= window.getX() + window.getWidth()
				|| mouseY >= wy + window.getHeight())
				continue;
			
			int scroll = window.getScrollOffset() + dWheel;
			scroll = Math.min(scroll, 0);
			scroll = Math.max(scroll,
				-window.getInnerHeight() + window.getHeight() - 13);
			window.setScrollOffset(scroll);
			break;
		}
	}
	
	public boolean handleNavigatorPopupClick(double mouseX, double mouseY,
		int mouseButton)
	{
		boolean popupClicked =
			handlePopupMouseClick(mouseX, mouseY, mouseButton);
		
		if(popupClicked)
		{
			for(Popup popup : popups)
				if(popup.getOwner().getParent().isClosing())
					popup.close();
				
			popups.removeIf(Popup::isClosing);
		}
		
		return popupClicked;
	}
	
	public void handleNavigatorMouseClick(double cMouseX, double cMouseY,
		int mouseButton, Window window)
	{
		if(mouseButton == GLFW.GLFW_MOUSE_BUTTON_LEFT)
			leftMouseButtonPressed = true;
		
		handleComponentMouseClick(window, cMouseX, cMouseY, mouseButton);
		
		for(Popup popup : popups)
			if(popup.getOwner().getParent().isClosing())
				popup.close();
			
		popups.removeIf(Popup::isClosing);
	}
	
	private boolean handlePopupMouseClick(double mouseX, double mouseY,
		int mouseButton)
	{
		for(int i = popups.size() - 1; i >= 0; i--)
		{
			Popup popup = popups.get(i);
			Component owner = popup.getOwner();
			Window parent = owner.getParent();
			
			int x0 = parent.getX() + owner.getX();
			int y0 = parent.getY() + getWindowAnimOffsetY(parent) + 13
				+ parent.getScrollOffset() + owner.getY();
			
			int x1 = x0 + popup.getX();
			int y1 = y0 + popup.getY();
			int x2 = x1 + popup.getWidth();
			int y2 = y1 + popup.getHeight();
			
			if(mouseX < x1 || mouseY < y1)
				continue;
			if(mouseX >= x2 || mouseY >= y2)
				continue;
			
			int cMouseX = (int)(mouseX - x0);
			int cMouseY = (int)(mouseY - y0);
			popup.handleMouseClick(cMouseX, cMouseY, mouseButton);
			
			popups.remove(i);
			popups.add(popup);
			return true;
		}
		
		return false;
	}
	
	private void handleWindowMouseClick(int mouseX, int mouseY, int mouseButton)
	{
		boolean windowClicked = false;
		for(int i = windows.size() - 1; i >= 0; i--)
		{
			Window window = windows.get(i);
			if(window.isInvisible())
				continue;
			
			int x1 = window.getX();
			int y1 = window.getY() + getWindowAnimOffsetY(window);
			int x2 = x1 + window.getWidth();
			int y2 = y1 + window.getHeight();
			int y3 = y1 + 13;
			
			if(window.isMinimized())
				y2 = y3;
			
			if(mouseX < x1 || mouseY < y1)
				continue;
			if(mouseX >= x2 || mouseY >= y2)
				continue;
			
			windowClicked = true;
			
			if(mouseY < y3)
				handleTitleBarMouseClick(window, mouseX, mouseY, mouseButton);
			else if(!window.isMinimized())
			{
				window.validate();
				
				int cMouseX = mouseX - x1;
				int cMouseY = mouseY - y3;
				
				if(window.isScrollingEnabled() && mouseX >= x2 - 3)
					handleScrollbarMouseClick(window, cMouseX, cMouseY,
						mouseButton);
				else
				{
					if(window.isScrollingEnabled())
						cMouseY -= window.getScrollOffset();
					
					handleComponentMouseClick(window, cMouseX, cMouseY,
						mouseButton);
				}
				
			}else
				continue;
			
			windows.remove(i);
			windows.add(window);
			break;
		}
		
		if(!windowClicked)
		{
			for(Window window : windows)
				if(window instanceof SettingsWindow)
					window.close();
		}
	}
	
	private void handleTitleBarMouseClick(Window window, int mouseX, int mouseY,
		int mouseButton)
	{
		int x2 = window.getX() + window.getWidth();
		int y1 = window.getY() + getWindowAnimOffsetY(window);
		if(window.isMinimizable() && mouseButton == 0 && mouseX >= x2 - 12
			&& mouseX <= x2 - 3 && mouseY >= y1 + 2 && mouseY <= y1 + 11)
		{
			window.setMinimized(!window.isMinimized());
			if(WURST.getHax().clickGuiHack.areAnimationsEnabled())
				applyFixedLayout();
			saveWindows();
			return;
		}
		
		if(mouseButton == 1)
		{
			window.setMinimized(!window.isMinimized());
			if(WURST.getHax().clickGuiHack.areAnimationsEnabled())
				applyFixedLayout();
			saveWindows();
			return;
		}
		if(mouseButton != 0)
			return;
		if(WURST.getHax().clickGuiHack.areAnimationsEnabled())
			return;
		window.startDragging(mouseX, mouseY);
	}
	
	private void handleScrollbarMouseClick(Window window, int mouseX,
		int mouseY, int mouseButton)
	{
		if(mouseButton != GLFW.GLFW_MOUSE_BUTTON_LEFT)
			return;
		
		if(mouseX >= window.getWidth() - 1)
			return;
		
		double outerHeight = window.getHeight() - 13;
		double innerHeight = window.getInnerHeight();
		double maxScrollbarHeight = outerHeight - 2;
		int scrollbarY =
			(int)(outerHeight * (-window.getScrollOffset() / innerHeight) + 1);
		int scrollbarHeight =
			(int)(maxScrollbarHeight * outerHeight / innerHeight);
		
		if(mouseY < scrollbarY || mouseY >= scrollbarY + scrollbarHeight)
			return;
		
		window.startDraggingScrollbar(
			window.getY() + getWindowAnimOffsetY(window) + 13 + mouseY);
	}
	
	private void handleComponentMouseClick(Window window, double mouseX,
		double mouseY, int mouseButton)
	{
		for(int i2 = window.countChildren() - 1; i2 >= 0; i2--)
		{
			Component c = window.getChild(i2);
			
			if(mouseX < c.getX() || mouseY < c.getY())
				continue;
			if(mouseX >= c.getX() + c.getWidth()
				|| mouseY >= c.getY() + c.getHeight())
				continue;
			
			c.handleMouseClick(mouseX, mouseY, mouseButton);
			break;
		}
	}
	
	public void render(GuiGraphics context, int mouseX, int mouseY,
		float partialTicks)
	{
		updateColors();
		
		int targetMouseX = confirmModalOpen ? Integer.MIN_VALUE : mouseX;
		int targetMouseY = confirmModalOpen ? Integer.MIN_VALUE : mouseY;
		
		for(Window window : windows)
			if(window instanceof SettingsWindow)
			{
				SettingsWindow sw = (SettingsWindow)window;
				if(sw.getParentWindow().isMinimized())
					sw.close();
			}
		windows.removeIf(Window::isClosing);
		
		PoseStack matrixStack = context.pose();
		matrixStack.pushPose();
		
		tooltip = "";
		for(Window window : windows)
		{
			if(window.isInvisible())
				continue;
			
			if(window.isDragging())
				if(!confirmModalOpen && leftMouseButtonPressed
					&& !WURST.getHax().clickGuiHack.areAnimationsEnabled())
					window.dragTo(targetMouseX, targetMouseY);
				else
				{
					window.stopDragging();
					saveWindows();
				}
			
			if(window.isDraggingScrollbar())
				if(!confirmModalOpen && leftMouseButtonPressed)
					window.dragScrollbarTo(
						targetMouseY - getWindowAnimOffsetY(window));
				else
					window.stopDraggingScrollbar();
				
			matrixStack.translate(0, 0, 300);
			renderWindow(context, window, targetMouseX, targetMouseY,
				partialTicks, getWindowAnimOffsetY(window));
		}
		
		renderPopups(context, targetMouseX, targetMouseY);
		if(!confirmModalOpen)
			renderTooltip(context, targetMouseX, targetMouseY);
		
		matrixStack.popPose();
	}
	
	public void renderConfirmationModal(GuiGraphics context, int mouseX,
		int mouseY)
	{
		if(!confirmModalOpen || MC.screen == null)
			return;
		
		int sw = MC.screen.width;
		int sh = MC.screen.height;
		int mx1 = (sw - MODAL_WIDTH) / 2;
		int my1 = (sh - MODAL_HEIGHT) / 2;
		int mx2 = mx1 + MODAL_WIDTH;
		int my2 = my1 + MODAL_HEIGHT;
		int my3 = my1 + 14;
		
		PoseStack matrixStack = context.pose();
		matrixStack.pushPose();
		matrixStack.translate(0, 0, 4000);
		
		context.fill(0, 0, sw, sh, 0xAA000000);
		context.fill(mx1, my3, mx2, my2, 0xFF0A0A0A);
		context.fill(mx1, my1, mx2, my3, 0xFFA273A6);
		RenderUtils.drawBorder2D(context, mx1, my1, mx2, my2, 0xFFA273A6);
		RenderUtils.drawLine2D(context, mx1, my3, mx2, my3, 0xFFA273A6);
		
		Font tr = MC.font;
		context.drawString(tr, modern("Enable Animations?"), mx1 + 6, my1 + 3,
			0xFFFFFFFF, false);
		
		String warning = ChatUtils.wrapText(
			"Enabling animations will reset and lock all window positions. You will only be able to minimize or expand windows, not move them.",
			MODAL_WIDTH - 16);
		String[] lines = warning.split("\n");
		for(int i = 0; i < lines.length; i++)
			context.drawString(tr, modern(lines[i]), mx1 + 8,
				my3 + 7 + i * (tr.lineHeight + 1), 0xFFE0E0E0, false);
		
		int btnW = 84;
		int gap = 10;
		int enableX1 = mx1 + (MODAL_WIDTH - (btnW * 2 + gap)) / 2;
		int enableX2 = enableX1 + btnW;
		int cancelX1 = enableX2 + gap;
		int cancelX2 = cancelX1 + btnW;
		int btnY1 = my2 - 22;
		int btnY2 = my2 - 6;
		
		boolean hoverEnable = mouseX >= enableX1 && mouseX < enableX2
			&& mouseY >= btnY1 && mouseY < btnY2;
		boolean hoverCancel = mouseX >= cancelX1 && mouseX < cancelX2
			&& mouseY >= btnY1 && mouseY < btnY2;
		
		context.fill(enableX1, btnY1, enableX2, btnY2,
			hoverEnable ? 0xFFB888BC : 0xFFA273A6);
		RenderUtils.drawBorder2D(context, enableX1, btnY1, enableX2, btnY2,
			0xFFD8A8DC);
		String enableTxt = "Enable";
		context.drawString(tr, modern(enableTxt),
			enableX1 + (btnW - tr.width(enableTxt)) / 2, btnY1 + 4, 0xFFFFFFFF,
			false);
		
		context.fill(cancelX1, btnY1, cancelX2, btnY2,
			hoverCancel ? 0xFF262626 : 0xFF161616);
		RenderUtils.drawBorder2D(context, cancelX1, btnY1, cancelX2, btnY2,
			0xFFA273A6);
		String cancelTxt = "Cancel";
		context.drawString(tr, modern(cancelTxt),
			cancelX1 + (btnW - tr.width(cancelTxt)) / 2, btnY1 + 4, 0xFFE0E0E0,
			false);
		
		matrixStack.popPose();
	}
	
	public void renderPopups(GuiGraphics context, int mouseX, int mouseY)
	{
		PoseStack matrixStack = context.pose();
		for(Popup popup : popups)
		{
			Component owner = popup.getOwner();
			Window parent = owner.getParent();
			
			int x1 = parent.getX() + owner.getX();
			int y1 = parent.getY() + getWindowAnimOffsetY(parent) + 13
				+ parent.getScrollOffset() + owner.getY();
			
			matrixStack.pushPose();
			matrixStack.translate(x1, y1, 300);
			
			int cMouseX = mouseX - x1;
			int cMouseY = mouseY - y1;
			popup.render(context, cMouseX, cMouseY);
			
			matrixStack.popPose();
		}
	}
	
	public void renderTooltip(GuiGraphics context, int mouseX, int mouseY)
	{
		PoseStack matrixStack = context.pose();
		
		if(tooltip.isEmpty())
			return;
		
		String[] lines = tooltip.split("\n");
		Font tr = MC.font;
		
		int tw = 0;
		int th = lines.length * tr.lineHeight;
		for(String line : lines)
		{
			int lw = tr.width(line);
			if(lw > tw)
				tw = lw;
		}
		int sw = MC.screen.width;
		int sh = MC.screen.height;
		
		int xt1 = mouseX + tw + 11 <= sw ? mouseX + 8 : mouseX - tw - 8;
		int xt2 = xt1 + tw + 3;
		int yt1 = mouseY + th - 2 <= sh ? mouseY - 4 : mouseY - th - 4;
		int yt2 = yt1 + th + 2;
		
		matrixStack.pushPose();
		matrixStack.translate(0, 0, 300);
		
		// background
		context.fill(xt1, yt1, xt2, yt2,
			RenderUtils.toIntColor(bgColor, ttOpacity));
		
		// outline
		RenderUtils.drawBorder2D(context, xt1, yt1, xt2, yt2,
			RenderUtils.toIntColor(acColor, 0.5F));
		
		// text
		for(int i = 0; i < lines.length; i++)
			context.drawString(tr, modern(lines[i]), xt1 + 2,
				yt1 + 2 + i * tr.lineHeight, txtColor, false);
		
		matrixStack.popPose();
	}
	
	public void renderPinnedWindows(GuiGraphics context, float partialTicks)
	{
		PoseStack matrixStack = context.pose();
		matrixStack.pushPose();
		
		for(Window window : windows)
			if(window.isPinned() && !window.isInvisible())
			{
				matrixStack.translate(0, 0, 300);
				renderWindow(context, window, Integer.MIN_VALUE,
					Integer.MIN_VALUE, partialTicks, 0);
			}
		
		matrixStack.popPose();
	}
	
	public void updateColors()
	{
		ClickGuiHack clickGui = WURST.getHax().clickGuiHack;
		opacity = 1.0F;
		ttOpacity = clickGui.getTooltipOpacity();
		bgColor = clickGui.getBackgroundColor();
		txtColor = clickGui.getTextColor();
		
		acColor = new float[]{0.635F, 0.451F, 0.651F};
	}
	
	private int getWindowMaxHeight(Window window)
	{
		if(window instanceof SettingsWindow)
			return 200;
		
		switch(window.getTitle().toLowerCase())
		{
			case "render":
			return 445;
			case "movement":
			return 397;
			case "blocks":
			return 317;
			case "combat":
			return 301;
			case "other":
			return 269;
			default:
			return 397;
		}
	}
	
	private void renderWindow(GuiGraphics context, Window window, int mouseX,
		int mouseY, float partialTicks, int offsetY)
	{
		int x1 = window.getX();
		int y1 = window.getY() + offsetY;
		int x2 = x1 + window.getWidth();
		int y2 = y1 + window.getHeight();
		int y3 = y1 + 13;
		
		int windowBgColor = 0xFF0A0A0A;
		int outlineColor = 0xFFA273A6;
		
		PoseStack matrixStack = context.pose();
		
		if(window.isMinimized())
			y2 = y3;
		
		if(y2 <= 0)
			return;
		
		if(mouseX >= x1 && mouseY >= y1 && mouseX < x2 && mouseY < y2)
			tooltip = "";
		
		if(!window.isMinimized())
		{
			window.setMaxHeight(getWindowMaxHeight(window));
			window.validate();
			y2 = y1 + window.getHeight();
			if(y2 <= 0)
				return;
			context.fill(x1, y3, x2, y2, 0xFF0A0A0A);
			
			// scrollbar
			if(window.isScrollingEnabled())
			{
				int xs1 = x2 - 3;
				int xs2 = xs1 + 2;
				int xs3 = x2;
				
				double outerHeight = y2 - y3;
				double innerHeight = window.getInnerHeight();
				double maxScrollbarHeight = outerHeight - 2;
				double scrollbarY =
					outerHeight * (-window.getScrollOffset() / innerHeight) + 1;
				double scrollbarHeight =
					maxScrollbarHeight * outerHeight / innerHeight;
				
				int ys1 = y3;
				int ys2 = y2;
				int ys3 = ys1 + (int)scrollbarY;
				int ys4 = ys3 + (int)scrollbarHeight;
				
				// window background
				context.fill(xs2, ys1, xs3, ys2, windowBgColor);
				context.fill(xs1, ys1, xs2, ys3, windowBgColor);
				context.fill(xs1, ys4, xs2, ys2, windowBgColor);
				
				boolean hovering = mouseX >= xs1 && mouseY >= ys3
					&& mouseX < xs2 && mouseY < ys4;
				
				// scrollbar
				int scrollbarColor = hovering ? 0xFFD8A8DC : 0xFFA273A6;
				context.fill(xs1, ys3, xs2, ys4, scrollbarColor);
				
				// outline
				RenderUtils.drawBorder2D(context, xs1, ys3, xs2, ys4,
					outlineColor);
			}
			
			int x3 = x1 + 2;
			int x4 = window.isScrollingEnabled() ? x2 - 3 : x2;
			int x5 = x4 - 2;
			int y4 = y3 + window.getScrollOffset();
			
			// window background
			// left & right
			context.fill(x1, y3, x3, y2, windowBgColor);
			context.fill(x5, y3, x4, y2, windowBgColor);
			
			int sy1 = Math.max(0, y3);
			int sy2 = Math.max(sy1, y2);
			if(sy2 > sy1)
			{
				context.enableScissor(x1, sy1, x2, sy2);
				
				matrixStack.pushPose();
				matrixStack.translate(x1, y4, 0);
				
				int xc1 = 2;
				int xc2 = x5 - x1;
				for(int i = 0; i < window.countChildren(); i++)
				{
					int yc1 = window.getChild(i).getY();
					int yc2 = yc1 - 2;
					context.fill(xc1, yc2, xc2, yc1, windowBgColor);
				}
				
				int yc1;
				if(window.countChildren() == 0)
					yc1 = 0;
				else
				{
					Component lastChild =
						window.getChild(window.countChildren() - 1);
					yc1 = lastChild.getY() + lastChild.getHeight();
				}
				int yc2 = yc1 + 2;
				context.fill(xc1, yc2, xc2, yc1, windowBgColor);
				
				int cMouseX = mouseX - x1;
				int cMouseY = mouseY - y4;
				for(int i = 0; i < window.countChildren(); i++)
					window.getChild(i).render(context, cMouseX, cMouseY,
						partialTicks);
				
				matrixStack.popPose();
				context.disableScissor();
			}
		}
		
		// window outline
		RenderUtils.drawBorder2D(context, x1, y1, x2, y2, outlineColor);
		
		// title bar separator line
		if(!window.isMinimized())
			RenderUtils.drawLine2D(context, x1, y3, x2, y3, outlineColor);
		
		// title bar background
		int titleBgColor = 0xFFA273A6;
		context.fill(x1, y1, x2, y3, titleBgColor);
		
		Font tr = MC.font;
		String titleText = window.getTitle();
		
		context.drawString(tr, modern(titleText), x1 + 6, y1 + 2, 0xFFFFFFFF,
			false);
		
		if(window.isMinimizable())
		{
			int bx1 = x2 - 12;
			int by1 = y1 + 2;
			String buttonText = window.isMinimized() ? "+" : "-";
			context.drawString(tr, buttonText,
				bx1 + (9 - tr.width(buttonText)) / 2,
				by1 + (9 - tr.lineHeight) / 2 + 1, 0xFFFFFFFF, false);
		}
	}
	
	public float[] getBgColor()
	{
		return bgColor;
	}
	
	public float[] getAcColor()
	{
		return acColor;
	}
	
	public int getTxtColor()
	{
		return txtColor;
	}
	
	public float getOpacity()
	{
		return opacity;
	}
	
	public float getTooltipOpacity()
	{
		return ttOpacity;
	}
	
	public void setTooltip(String tooltip)
	{
		this.tooltip = Objects.requireNonNull(tooltip);
	}
	
	public void addWindow(Window window)
	{
		if(window instanceof SettingsWindow)
		{
			for(Window w : windows)
				if(w instanceof SettingsWindow)
					w.close();
		}
		windows.add(window);
	}
	
	public void addPopup(Popup popup)
	{
		popups.add(popup);
	}
	
	public boolean isLeftMouseButtonPressed()
	{
		return leftMouseButtonPressed;
	}
	
	public ArrayList<Window> getWindows()
	{
		return windows;
	}
}
