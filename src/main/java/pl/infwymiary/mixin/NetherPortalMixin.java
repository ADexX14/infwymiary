package pl.infwymiary.mixin;

import net.minecraft.block.NetherPortalBlock;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.TeleportTarget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import pl.infwymiary.Dimensions;

import java.util.stream.Collectors;

@Mixin(NetherPortalBlock.class)
public class NetherPortalMixin {
    @Inject(method = "createTeleportTarget", at = @At("HEAD"), cancellable = true)
    private void infwymiary$teleport(ServerWorld world, Entity entity, BlockPos pos,
                                     CallbackInfoReturnable<TeleportTarget> cir) {
        BlockPos portal = pos.toImmutable();
        if (entity instanceof ItemEntity item) {
            String text = infwymiary$bookText(item.getStack());
            if (text != null) {
                item.discard();
                Dimensions.queue(() -> Dimensions.linkPortal(world, portal, text));
                cir.setReturnValue(null);
                return;
            }
        }
        String target = Dimensions.link(world, portal);
        if (target == null) return; // zwykły portal do Netheru
        if (entity instanceof ServerPlayerEntity player) {
            Dimensions.queue(() -> Dimensions.use(player, target));
        }
        cir.setReturnValue(null);
    }

    private static String infwymiary$bookText(ItemStack stack) {
        String text = null;
        var written = stack.get(DataComponentTypes.WRITTEN_BOOK_CONTENT);
        var writable = stack.get(DataComponentTypes.WRITABLE_BOOK_CONTENT);
        if (written != null) {
            text = written.pages().stream().map(p -> p.raw().getString()).collect(Collectors.joining("\n"));
        } else if (writable != null) {
            text = writable.pages().stream().map(p -> p.raw()).collect(Collectors.joining("\n"));
        }
        if (text == null || text.isBlank()) return null;
        // "@" jest zarezerwowane dla portali powrotnych.
        return text.strip().replaceFirst("^@+", "_");
    }
}
