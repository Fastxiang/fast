package com.main.fast.blade;

import com.google.gson.JsonArray;
import com.google.gson.JsonDeserializationContext;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.main.fast.Fast;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

import net.minecraft.client.renderer.FaceInfo;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.Material;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.ModelState;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.client.model.IModelBuilder;
import net.minecraftforge.client.model.geometry.IGeometryBakingContext;
import net.minecraftforge.client.model.geometry.IGeometryLoader;
import net.minecraftforge.client.model.geometry.SimpleUnbakedGeometry;
import net.minecraftforge.client.model.pipeline.QuadBakingVertexConsumer;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * 双剑的立体模型：直接读 Blockbench 工程（{@code aincrad_twin_blades.bbmodel}）里的方块。
 *
 * <p>「以握把为原点」是这套动画的前提：{@link TwinBladeRig} 给出的 Grip 位置就是握把，
 * 因此每个方块都要先减掉所属剑的 {@code origin} 再按 1/16 缩放，
 * 这样 pose 的原点正好落在虎口上。</p>
 *
 * <p>大剑的模型烘焙跟着大剑本身一起放在前置模组里，这里只保留 twin 这一支。</p>
 */
final class TwinBladeGeometry extends SimpleUnbakedGeometry<TwinBladeGeometry> {

    private final CollectionModel collection;
    private final JsonObject sword;
    private final Vector3f grip;

    private TwinBladeGeometry(CollectionModel collection, JsonObject sword) {
        this.collection = collection;
        this.sword = sword;
        this.grip = vector(sword, "origin");
    }

    @Override
    public BakedModel bake(
            IGeometryBakingContext context,
            ModelBaker baker,
            Function<Material, TextureAtlasSprite> sprites,
            ModelState state,
            ItemOverrides overrides,
            ResourceLocation id
    ) {
        return super.bake(context, baker, sprites, state, overrides, id);
    }

    @Override
    protected void addQuads(
            IGeometryBakingContext context,
            IModelBuilder<?> builder,
            ModelBaker baker,
            Function<Material, TextureAtlasSprite> sprites,
            ModelState state,
            ResourceLocation id
    ) {
        TextureAtlasSprite sprite = sprites.apply(context.getMaterial("blade"));
        QuadBakingVertexConsumer consumer = new QuadBakingVertexConsumer(builder::addUnculledFace);
        consumer.setSprite(sprite);
        consumer.setTintIndex(-1);
        consumer.setShade(true);
        bakeGroup(sword, consumer, sprite);
    }

    private void bakeGroup(JsonObject group, QuadBakingVertexConsumer consumer, TextureAtlasSprite sprite) {
        for (JsonElement child : group.getAsJsonArray("children")) {
            if (child.isJsonObject()) {
                bakeGroup(child.getAsJsonObject(), consumer, sprite);
            } else {
                bakeCube(collection.cubes.get(child.getAsString()), consumer, sprite);
            }
        }
    }

    private void bakeCube(JsonObject cube, QuadBakingVertexConsumer consumer, TextureAtlasSprite sprite) {
        Vector3f from = vector(cube, "from");
        Vector3f to = vector(cube, "to");
        Vector3f pivot = vector(cube, "origin");
        Vector3f angles = vector(cube, "rotation").mul((float) (Math.PI / 180.0));
        Quaternionf rotation = new Quaternionf().rotateZYX(angles.z(), angles.y(), angles.x());
        float[] bounds = new float[6];
        bounds[FaceInfo.Constants.MIN_X] = from.x();
        bounds[FaceInfo.Constants.MIN_Y] = from.y();
        bounds[FaceInfo.Constants.MIN_Z] = from.z();
        bounds[FaceInfo.Constants.MAX_X] = to.x();
        bounds[FaceInfo.Constants.MAX_Y] = to.y();
        bounds[FaceInfo.Constants.MAX_Z] = to.z();

        JsonObject faces = cube.getAsJsonObject("faces");
        for (Direction direction : Direction.values()) {
            JsonObject face = faces.getAsJsonObject(direction.getName());
            if (face == null || !face.has("texture") || face.get("texture").isJsonNull()) continue;

            JsonArray uv = face.getAsJsonArray("uv");
            Vector3f normal = new Vector3f(direction.getStepX(), direction.getStepY(), direction.getStepZ())
                    .rotate(rotation);
            consumer.setDirection(Direction.getNearest(normal.x(), normal.y(), normal.z()));
            FaceInfo vertices = FaceInfo.fromFacing(direction);

            for (int corner = 0; corner < 4; corner++) {
                FaceInfo.VertexInfo vertex = vertices.getVertexInfo(corner);
                Vector3f position = new Vector3f(bounds[vertex.xFace], bounds[vertex.yFace], bounds[vertex.zFace])
                        .sub(pivot).rotate(rotation).add(pivot).sub(grip)
                        .mul(1.0F / 16.0F).add(0.5F, 0.5F, 0.5F);
                float u = sprite.getU(16.0F * uv.get(corner < 2 ? 0 : 2).getAsFloat() / collection.width);
                float v = sprite.getV(16.0F * uv.get(corner == 0 || corner == 3 ? 1 : 3).getAsFloat() / collection.height);
                consumer.vertex(position.x(), position.y(), position.z())
                        .color(255, 255, 255, 255)
                        .uv(u, v)
                        .uv2(0, 0)
                        .normal(normal.x(), normal.y(), normal.z())
                        .endVertex();
            }
        }
    }

    private static Vector3f vector(JsonObject object, String key) {
        JsonArray values = object.getAsJsonArray(key);
        return new Vector3f(values.get(0).getAsFloat(), values.get(1).getAsFloat(), values.get(2).getAsFloat());
    }

    static final class Loader implements IGeometryLoader<TwinBladeGeometry> {

        private CollectionModel twins;

        @Override
        public synchronized TwinBladeGeometry read(JsonObject json, JsonDeserializationContext context) {
            if (twins == null) twins = loadCollection();
            String style = json.get("style").getAsString();
            JsonObject sword = twins.swords.get(style);
            if (sword == null) throw new JsonParseException("Unknown twin blade group: " + style);
            return new TwinBladeGeometry(twins, sword);
        }

        private static CollectionModel loadCollection() {
            String source = "/assets/" + Fast.MODID + "/models/source/aincrad_twin_blades.bbmodel";
            try (InputStream data = TwinBladeGeometry.class.getResourceAsStream(source)) {
                if (data == null) throw new JsonParseException("Missing twin blade model: " + source);

                JsonObject model = JsonParser.parseReader(new InputStreamReader(data, StandardCharsets.UTF_8))
                        .getAsJsonObject();

                Map<String, JsonObject> cubes = new HashMap<>();
                for (JsonElement element : model.getAsJsonArray("elements")) {
                    JsonObject cube = element.getAsJsonObject();
                    cubes.put(cube.get("uuid").getAsString(), cube);
                }

                Map<String, JsonObject> swords = new HashMap<>();
                for (JsonElement element : model.getAsJsonArray("outliner")) {
                    JsonObject sword = element.getAsJsonObject();
                    swords.put(sword.get("name").getAsString(), sword);
                }

                JsonObject resolution = model.getAsJsonObject("resolution");
                return new CollectionModel(Map.copyOf(cubes), Map.copyOf(swords),
                        resolution.get("width").getAsInt(), resolution.get("height").getAsInt());
            } catch (IOException exception) {
                throw new JsonParseException("Could not read twin blade model: " + source, exception);
            }
        }
    }

    private record CollectionModel(Map<String, JsonObject> cubes, Map<String, JsonObject> swords, int width, int height) {
    }
}
