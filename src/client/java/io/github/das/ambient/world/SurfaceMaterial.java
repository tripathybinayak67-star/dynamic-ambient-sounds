package io.github.das.ambient.world;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.state.BlockState;

public enum SurfaceMaterial {
	STONE("stone", 0.14f),
	WOOD("wood", 0.34f),
	GRASS("grass", 0.55f),
	SAND("sand", 0.50f),
	SNOW("snow", 0.72f),
	METAL("metal", 0.08f),
	GLASS("glass", 0.10f),
	ICE("ice", 0.12f),
	MUD("mud", 0.62f),
	SCULK("sculk", 0.45f),
	NETHER("nether", 0.22f),
	WOOL("wool", 0.88f);

	private final String label;
	private final float absorption;

	SurfaceMaterial(String label, float absorption) {
		this.label = label;
		this.absorption = absorption;
	}

	public String label() {
		return label;
	}

	public float absorption() {
		return absorption;
	}

	public static SurfaceMaterial classify(BlockState state) {
		if (state == null || state.isAir()) {
			return STONE;
		}
		Identifier id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
		String path = id.getPath();

		if (path.contains("wool") || path.contains("carpet") || path.contains("bed") || path.contains("hay") || path.contains("moss_carpet")) {
			return WOOL;
		}
		if (path.contains("sculk")) {
			return SCULK;
		}
		if (path.contains("snow") || path.contains("powder_snow")) {
			return SNOW;
		}
		if (path.contains("ice") || path.contains("frosted")) {
			return ICE;
		}
		if (path.contains("glass") || path.contains("amethyst") || path.contains("crystal") || path.contains("lantern") || path.contains("beacon")) {
			return GLASS;
		}
		if (path.contains("iron") || path.contains("copper") || path.contains("gold") || path.contains("netherite")
				|| path.contains("anvil") || path.contains("chain") || path.contains("rail") || path.contains("hopper")
				|| path.contains("cauldron") || path.contains("bars") || path.contains("bell")) {
			return METAL;
		}
		if (path.contains("mud") || path.contains("slime") || path.contains("honey") || path.contains("sponge") || path.contains("clay")) {
			return MUD;
		}
		if (path.contains("sand") || path.contains("gravel") || path.contains("soul_soil")) {
			return SAND;
		}
		if (path.contains("nether") || path.contains("basalt") || path.contains("blackstone") || path.contains("magma") || path.contains("obsidian")) {
			return NETHER;
		}
		if (path.contains("wood") || path.contains("plank") || path.contains("log") || path.contains("stem")
				|| path.contains("bamboo") || path.contains("fence") || path.contains("chest") || path.contains("barrel")
				|| path.contains("bookshelf") || path.contains("door") || path.contains("trapdoor") || path.contains("slab_oak")) {
			return WOOD;
		}
		if (path.contains("grass") || path.contains("leaves") || path.contains("dirt") || path.contains("podzol")
				|| path.contains("mycelium") || path.contains("moss") || path.contains("farmland") || path.contains("roots")) {
			return GRASS;
		}
		return STONE;
	}
}
