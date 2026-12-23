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
import com.seibel.distanthorizons.core.wrapperInterfaces.modAccessor.ICubismAccessor;
import com.seibel.distanthorizons.core.wrapperInterfaces.world.ILevelWrapper;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Method;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Reads Cubism's public {@code dev.cubism.cube.SeamLayout} through reflection.
 * Only public methods already exposed by Cubism are called: {@code of(Level)}, {@code regionAt(int, int)}
 * and the {@code SPACE} constant. No Cubism code is copied.
 */
public abstract class AbstractCubismAccessorCommon implements ICubismAccessor
{
	private static final DhLogger LOGGER = new DhLoggerBuilder().build();
	
	private static final int FACE_COUNT = 6;
	private static final AtomicBoolean LOGGED_CUBE_LEVEL = new AtomicBoolean(false);
	
	private static boolean initialized = false;
	private static boolean available = false;
	private static Method ofLevelMethod;
	private static Method regionAtMethod;
	private static Method sharesSeamMethod;
	private static Method motionMethod;
	private static Method faceIndexAtMethod;
	private static Method ownerStorageMethod;
	private static java.lang.reflect.Field surfaceYField;
	private static int spaceRegion = FACE_COUNT;
	
	/** Cache per Minecraft level object, so the layout is not looked up on every chunk. */
	private static final Map<Object, Object> LAYOUT_BY_LEVEL = Collections.synchronizedMap(new WeakHashMap<>());
	
	
	
	private static void tryInit()
	{
		if (initialized)
		{
			return;
		}
		initialized = true;
		try
		{
			Class<?> layoutClass = Class.forName("dev.cubism.cube.SeamLayout");
			Class<?> levelClass = Class.forName("net.minecraft.world.level.Level");
			ofLevelMethod = layoutClass.getMethod("of", levelClass);
			regionAtMethod = layoutClass.getMethod("regionAt", int.class, int.class);
			sharesSeamMethod = layoutClass.getMethod("sharesSeam", int.class, int.class);
			motionMethod = layoutClass.getMethod("motion", int.class, int.class);
			faceIndexAtMethod = layoutClass.getMethod("faceIndexAt", int.class);
			ownerStorageMethod = layoutClass.getMethod("ownerStorage", int.class, int.class, int.class, int[].class);
			surfaceYField = layoutClass.getField("surfaceY");
			try
			{
				spaceRegion = layoutClass.getField("SPACE").getInt(null);
			}
			catch (NoSuchFieldException e)
			{
				spaceRegion = FACE_COUNT;
			}
			available = true;
		}
		catch (Throwable e)
		{
			available = false;
			LOGGER.warn("Cubism is loaded but its cube layout is not available: [" + e + "].");
		}
	}
	
	@Nullable
	private static Object getLayout(ILevelWrapper levelWrapper)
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
		
		Object cached = LAYOUT_BY_LEVEL.get(level);
		if (cached != null)
		{
			return cached;
		}
		
		try
		{
			Object layout = ofLevelMethod.invoke(null, level);
			if (layout != null)
			{
				LAYOUT_BY_LEVEL.put(level, layout);
				if (LOGGED_CUBE_LEVEL.compareAndSet(false, true))
				{
					LOGGER.info("Cubism cube level detected: DH will keep only face terrain and render the current face.");
				}
			}
			return layout;
		}
		catch (Throwable e)
		{
			LOGGER.warn("Cubism layout lookup failed: [" + e + "].");
			available = false;
			return null;
		}
	}
	
	private static int regionAt(Object layout, int blockX, int blockZ)
	{
		try
		{
			return (int) regionAtMethod.invoke(layout, blockX, blockZ);
		}
		catch (Throwable e)
		{
			available = false;
			LOGGER.warn("Cubism region lookup failed: [" + e + "].");
			return -1;
		}
	}
	
	
	
	@Override
	public String getModName() { return "Cubism"; }
	
	@Override
	public boolean isCubeLevel(ILevelWrapper levelWrapper)
	{
		return getLayout(levelWrapper) != null;
	}
	
	@Override
	public int getFaceAtBlock(ILevelWrapper levelWrapper, int blockX, int blockZ)
	{
		Object layout = getLayout(levelWrapper);
		if (layout == null)
		{
			return -1;
		}
		
		int region = regionAt(layout, blockX, blockZ);
		return (region >= 0 && region < FACE_COUNT) ? region : -1;
	}
	
	@Override
	public boolean isNonTerrainChunk(ILevelWrapper levelWrapper, int chunkX, int chunkZ)
	{
		Object layout = getLayout(levelWrapper);
		if (layout == null)
		{
			return false;
		}
		
		int minX = chunkX << 4;
		int minZ = chunkZ << 4;
		int maxX = minX + 15;
		int maxZ = minZ + 15;
		
		// Cubism's emptyChunk rule: a chunk whose middle lies in the space region is empty,
		// and a chunk whose corners touch no face region is empty as well.
		if (regionAt(layout, minX + 8, minZ + 8) == spaceRegion)
		{
			return true;
		}
		
		int[] cornerRegions =
			{
				regionAt(layout, minX, minZ),
				regionAt(layout, maxX, minZ),
				regionAt(layout, minX, maxZ),
				regionAt(layout, maxX, maxZ)
			};
		for (int region : cornerRegions)
		{
			if (region >= 0 && region < FACE_COUNT)
			{
				return false;
			}
		}
		return true;
	}
	
	@Override
	public int getSurfaceY(ILevelWrapper levelWrapper)
	{
		Object layout = getLayout(levelWrapper);
		if (layout == null || surfaceYField == null)
		{
			return Integer.MIN_VALUE;
		}
		try
		{
			return surfaceYField.getInt(layout);
		}
		catch (Throwable e)
		{
			available = false;
			LOGGER.warn("Cubism surface height lookup failed: [" + e + "].");
			return Integer.MIN_VALUE;
		}
	}
	
	@Override
	public boolean isBlockInFaceWedge(ILevelWrapper levelWrapper, int face, int blockX, int blockY, int blockZ)
	{
		Object layout = getLayout(levelWrapper);
		if (layout == null || ownerStorageMethod == null || faceIndexAtMethod == null)
		{
			return true;
		}
		try
		{
			int[] owner = new int[3];
			if (!(boolean) ownerStorageMethod.invoke(layout, blockX, blockY, blockZ, owner))
			{
				return false;
			}
			int ownerFace = (int) faceIndexAtMethod.invoke(layout, owner[0]);
			return ownerFace == face;
		}
		catch (Throwable e)
		{
			available = false;
			LOGGER.warn("Cubism wedge lookup failed: [" + e + "].");
			return true;
		}
	}
	
	@Override
	public boolean sharesSeam(ILevelWrapper levelWrapper, int face, int otherFace)
	{
		Object layout = getLayout(levelWrapper);
		if (layout == null || sharesSeamMethod == null)
		{
			return false;
		}
		try
		{
			return (boolean) sharesSeamMethod.invoke(layout, face, otherFace);
		}
		catch (Throwable e)
		{
			available = false;
			LOGGER.warn("Cubism seam lookup failed: [" + e + "].");
			return false;
		}
	}
	
	@Override
	public int[] getSeamMotion(ILevelWrapper levelWrapper, int fromFace, int toFace)
	{
		Object layout = getLayout(levelWrapper);
		if (layout == null || motionMethod == null)
		{
			return null;
		}
		try
		{
			int[] motion = (int[]) motionMethod.invoke(layout, fromFace, toFace);
			return motion == null ? null : motion.clone();
		}
		catch (Throwable e)
		{
			available = false;
			LOGGER.warn("Cubism seam motion lookup failed: [" + e + "].");
			return null;
		}
	}
	
}
