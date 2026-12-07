package com.main.fast.pawnshop.trade;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraftforge.fml.loading.FMLPaths;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * 客人外观的两套素材表。
 *
 * <ul>
 *   <li><b>原版皮肤</b>：Minecraft 默认 9 个角色的 64×64 贴图（取自 1.20.1 客户端 jar 的
 *       {@code textures/entity/player/wide/}），给 {@link PawnshopGuest} 用；</li>
 *   <li><b>女仆 / YSM 模型</b>：给 {@link PawnshopCustomer} 用，随机 YSM 模型
 *       （{@code config/yes_steve_model} 下的 zip / 解压包）或内置的东方女仆皮。</li>
 * </ul>
 *
 * <p>哪一位客人用哪一套，由 {@link PawnshopActors#create} 决定 —— 这里只负责挑素材。</p>
 */
public final class PawnshopCustomerSkins {

    // ------------------------------------------------------------------
    // 原版皮肤
    // ------------------------------------------------------------------

    private record VanillaSkin(String id, String name) {
    }

    private static final VanillaSkin[] vanillaSkins = {
            new VanillaSkin("steve", "npc.fast.skin.steve"),
            new VanillaSkin("alex", "npc.fast.skin.alex"),
            new VanillaSkin("ari", "npc.fast.skin.ari"),
            new VanillaSkin("efe", "npc.fast.skin.efe"),
            new VanillaSkin("kai", "npc.fast.skin.kai"),
            new VanillaSkin("makena", "npc.fast.skin.makena"),
            new VanillaSkin("noor", "npc.fast.skin.noor"),
            new VanillaSkin("sunny", "npc.fast.skin.sunny"),
            new VanillaSkin("zuri", "npc.fast.skin.zuri")
    };

    /** 第 index 张原版皮肤的贴图；越界自动绕回，旧存档里的怪值不会炸。 */
    public static ResourceLocation textureOf(int skin) {
        VanillaSkin picked = vanillaSkins[Math.floorMod(skin, vanillaSkins.length)];
        return new ResourceLocation("fast", "textures/entity/pawnshop/" + picked.id() + ".png");
    }

    /** 第 index 张原版皮肤的名字翻译键。 */
    public static String nameOf(int skin) {
        return vanillaSkins[Math.floorMod(skin, vanillaSkins.length)].name();
    }

    /**
     * 把存进实体的 {@code tradeName} 解析成显示组件。
     *
     * <p>存的是「皮肤翻译键·身份翻译键」（旧存档里直接是中文名）。取不到翻译时
     * {@link Component#translatable} 会原样显示 key，所以老存档里的中文名照常可读。</p>
     */
    public static Component displayTradeName(String name) {
        if (name == null || name.isEmpty()) {
            return Component.translatable("npc.fast.visitor");
        }
        int dot = name.indexOf('·');
        if (dot < 0) {
            return Component.translatable(name);
        }
        return Component.translatable(name.substring(0, dot))
                .append(Component.literal("·"))
                .append(Component.translatable(name.substring(dot + 1)));
    }

    /** 原版皮肤张数。 */
    public static int vanillaCount() {
        return vanillaSkins.length;
    }

    // ------------------------------------------------------------------
    // 女仆模型包
    // ------------------------------------------------------------------

    /** 女仆模型包里的 id + 中文显示名，挑脸熟的一批当来客。 */
    private record MaidSkin(String id, String name) {
    }

    private static final MaidSkin[] maidSkins = {
            new MaidSkin("touhou_little_maid:hakurei_reimu", "npc.fast.skin.reimu"),
            new MaidSkin("touhou_little_maid:kirisame_marisa", "npc.fast.skin.marisa"),
            new MaidSkin("touhou_little_maid:izayoi_sakuya", "npc.fast.skin.sakuya"),
            new MaidSkin("touhou_little_maid:remilia_scarlet", "npc.fast.skin.remilia"),
            new MaidSkin("touhou_little_maid:flandre_scarlet", "npc.fast.skin.flandre"),
            new MaidSkin("touhou_little_maid:konpaku_youmu", "npc.fast.skin.youmu"),
            new MaidSkin("touhou_little_maid:alice_margatroid", "npc.fast.skin.alice"),
            new MaidSkin("touhou_little_maid:patchouli_knowledge", "npc.fast.skin.patchouli"),
            new MaidSkin("touhou_little_maid:cirno", "npc.fast.skin.cirno"),
            new MaidSkin("touhou_little_maid:hong_meiling", "npc.fast.skin.meiling")
    };

    // ------------------------------------------------------------------
    // YSM 模型
    // ------------------------------------------------------------------

    /** id 用 YSM 注册表格式，texture 用包里 default_texture（没写就 texture）。 */
    private record YsmModel(String id, String texture, String name) {
    }

    private static List<YsmModel> ysmModels;
    private static long scannedAt;

    private PawnshopCustomerSkins() {
    }

    /**
     * 给女仆型客人套外观：<b>YSM 模型优先，没有就内置女仆皮</b>。
     *
     * <p>原版皮肤那条路走 {@link PawnshopGuest}，不经过这里。</p>
     */
    public static void applyMaid(PawnshopCustomer customer, RandomSource random) {
        List<YsmModel> ysm = ysmModels();
        if (!ysm.isEmpty() && random.nextBoolean()) {
            YsmModel model = ysm.get(random.nextInt(ysm.size()));
            customer.setIsYsmModel(true);
            customer.setYsmModel(model.id(), model.texture(), Component.literal(model.name()));
            customer.setTradeName(model.name());
            return;
        }

        MaidSkin skin = maidSkins[random.nextInt(maidSkins.length)];
        customer.setIsYsmModel(false);
        customer.setModelId(skin.id());
        customer.setTradeName(skin.name());
    }

    /** 当前可用 YSM 模型（扫 config/yes_steve_model/{custom,builtin}）。 */
    public static List<YsmModel> ysmModels() {
        long now = System.currentTimeMillis();
        if (ysmModels != null && now - scannedAt < 30_000L) {
            return ysmModels;
        }
        List<YsmModel> found = new ArrayList<>();
        Path root = FMLPaths.CONFIGDIR.get().resolve("yes_steve_model");
        scanCustom(root.resolve("custom"), found);
        scanBuiltin(root.resolve("builtin"), found);
        ysmModels = found;
        scannedAt = now;
        return found;
    }

    private static void scanCustom(Path dir, List<YsmModel> out) {
        if (!Files.isDirectory(dir)) {
            return;
        }
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir)) {
            for (Path child : stream) {
                String fileName = child.getFileName().toString();
                if (Files.isDirectory(child)) {
                    // 解压包：id 就是包文件夹名
                    Path json = child.resolve("ysm.json");
                    if (Files.isRegularFile(json)) {
                        out.add(readDir(json, fileName, fileName));
                    }
                } else if (fileName.endsWith(".zip")) {
                    YsmModel model = readZip(child, fileName);
                    if (model != null) {
                        out.add(model);
                    }
                }
            }
        } catch (Exception ignored) {
            // 读不到就当没有自定义模型
        }
    }

    /** zip 包：id 是带 .zip 的文件名（客户端注册表 key 实测如此）。 */
    private static YsmModel readZip(Path zip, String fileName) {
        try (ZipFile file = new ZipFile(zip.toFile())) {
            var entries = file.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                String path = entry.getName().replace('\\', '/');
                if (!path.endsWith("/ysm.json")) {
                    continue;
                }
                String folder = path.substring(0, path.length() - "/ysm.json".length());
                folder = folder.substring(folder.lastIndexOf('/') + 1);
                try (InputStream in = file.getInputStream(entry)) {
                    String json = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                    return new YsmModel(fileName, defaultTexture(json), nameOf(json, folder));
                }
            }
        } catch (Exception ignored) {
            // 坏包跳过
        }
        return null;
    }

    private static YsmModel readDir(Path json, String folder, String id) {
        try (InputStream in = Files.newInputStream(json)) {
            String text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            return new YsmModel(id, defaultTexture(text), nameOf(text, folder));
        } catch (Exception ignored) {
            return new YsmModel(id, "texture", folder);
        }
    }

    /** 内置包：id 是 包名/变体文件夹名。 */
    private static void scanBuiltin(Path dir, List<YsmModel> out) {
        if (!Files.isDirectory(dir)) {
            return;
        }
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir, Files::isDirectory)) {
            for (Path pack : stream) {
                String packName = pack.getFileName().toString();
                if ("default".equals(packName)) {
                    continue; // 默认模型不是一套可选的皮
                }
                Path json = pack.resolve("ysm.json");
                if (Files.isRegularFile(json)) {
                    out.add(readDir(json, packName, packName));
                    continue;
                }
                try (DirectoryStream<Path> variants = Files.newDirectoryStream(pack, Files::isDirectory)) {
                    for (Path variant : variants) {
                        Path variantJson = variant.resolve("ysm.json");
                        if (!Files.isRegularFile(variantJson)) {
                            continue;
                        }
                        String variantName = variant.getFileName().toString();
                        out.add(readDir(variantJson, variantName, packName + "/" + variantName));
                    }
                } catch (Exception ignored) {
                    // 这个包读不了就跳过
                }
            }
        } catch (Exception ignored) {
            // 同上
        }
    }

    /** 从 ysm.json 里抠 metadata.name（只认这一处，不引 JSON 库）。 */
    private static String nameOf(String json, String fallback) {
        String name = stringAfter(json, "name", json.indexOf("\"metadata\""));
        return name == null || name.isEmpty() ? fallback : name;
    }

    /** 从 ysm.json 的 properties.default_texture 读纹理名，没有就 texture。 */
    private static String defaultTexture(String json) {
        String texture = stringAfter(json, "default_texture", json.indexOf("\"properties\""));
        return texture == null || texture.isEmpty() ? "texture" : texture;
    }

    private static String stringAfter(String json, String key, int from) {
        if (json == null || from < 0) {
            return null;
        }
        int at = json.indexOf("\"" + key + "\"", from);
        if (at < 0) {
            return null;
        }
        int colon = json.indexOf(':', at);
        int start = colon < 0 ? -1 : json.indexOf('"', colon + 1);
        int end = start < 0 ? -1 : json.indexOf('"', start + 1);
        return start > 0 && end > start ? json.substring(start + 1, end) : null;
    }
}
