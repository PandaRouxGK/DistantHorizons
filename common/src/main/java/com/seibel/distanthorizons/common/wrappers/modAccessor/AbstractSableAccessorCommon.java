/*
 *    This file is part of the Distant Horizons mod
 *    licensed under the GNU LGPL v3 License.
 *
 *    Copyright (C) 2020 James Seibel
 *
 *    This program is free software: you can redistribute it and/or modify
 *    it under the terms of the GNU Lesser General Public License as published by
 *    the Free Software Foundation, version 3.
 *
 *    This program is distributed in the hope that it will be useful,
 *    but WITHOUT ANY WARRANTY; without even the implied warranty of
 *    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *    GNU Lesser General Public License for more details.
 *
 *    You should have received a copy of the GNU Lesser General Public License
 *    along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package com.seibel.distanthorizons.common.wrappers.modAccessor;

import com.seibel.distanthorizons.core.logging.DhLogger;
import com.seibel.distanthorizons.core.logging.DhLoggerBuilder;
import com.seibel.distanthorizons.core.wrapperInterfaces.modAccessor.ISableAccessor;
import com.seibel.distanthorizons.core.wrapperInterfaces.world.ILevelWrapper;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Reads Sable's public {@code SubLevelContainer.getContainer(Level).inBounds(int, int)} through reflection.
 * DH uses it to leave the sub-level plotyard out of its LOD data and LOD rendering.
 */
public abstract class AbstractSableAccessorCommon implements ISableAccessor
{
	private static final DhLogger LOGGER = new DhLoggerBuilder().build();
	
	private static final AtomicBoolean LOGGED_PLOT_SKIP = new AtomicBoolean(false);
	private static final AtomicBoolean LOGGED_LOOKUP_WARNING = new AtomicBoolean(false);
	
	private static boolean initialized = false;
	private static boolean available = false;
	private static Method getContainerMethod;
	private static Method inBoundsMethod;
	
	
	
	private static void tryInit()
	{
		if (initialized)
		{
			return;
		}
		initialized = true;
		try
		{
			Class<?> containerClass = Class.forName("dev.ryanhcode.sable.api.sublevel.SubLevelContainer");
			Class<?> levelClass = Class.forName("net.minecraft.world.level.Level");
			getContainerMethod = containerClass.getMethod("getContainer", levelClass);
			inBoundsMethod = containerClass.getMethod("inBounds", int.class, int.class);
			available = true;
		}
		catch (Throwable e)
		{
			available = false;
			LOGGER.warn("Sable is loaded but its plot container is not available: [" + e + "].");
		}
	}
	
	@Nullable
	private static Object getContainer(ILevelWrapper levelWrapper)
	{
		if (levelWrapper == null)
		{
			return null;
		}
		tryInit();
		if (!available)
		{
			return null;
		}
		
		Object level = levelWrapper.getWrappedMcObject();
		if (level == null)
		{
			return null;
		}
		
		try
		{
			return getContainerMethod.invoke(null, level);
		}
		catch (Throwable e)
		{
			// The container may not exist yet while the level is being created.
			if (LOGGED_LOOKUP_WARNING.compareAndSet(false, true))
			{
				LOGGER.warn("Sable plot container lookup failed for level [" + level.getClass().getName() + "]", e);
			}
			return null;
		}
	}
	
	
	
	@Override
	public String getModName() { return "Sable"; }
	
	@Override
	public boolean isPlotChunk(ILevelWrapper levelWrapper, int chunkX, int chunkZ)
	{
		Object container = getContainer(levelWrapper);
		if (container == null)
		{
			return false;
		}
		
		try
		{
			boolean inBounds = (boolean) inBoundsMethod.invoke(container, chunkX, chunkZ);
			if (inBounds && LOGGED_PLOT_SKIP.compareAndSet(false, true))
			{
				LOGGER.info("Sable sub-level plotyard detected: DH will skip its chunks and leave sub-levels out of LODs.");
			}
			return inBounds;
		}
		catch (Throwable e)
		{
			available = false;
			LOGGER.warn("Sable plot bounds lookup failed: [" + e + "].");
			return false;
		}
	}
	
}
