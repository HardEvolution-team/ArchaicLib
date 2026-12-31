package com.electrifiedded.archaiclib.modern.client;

import com.electrifiedded.archaiclib.modern.weapon.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.tileentity.TileEntityItemStackRenderer;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumHand;
import net.minecraftforge.client.event.*;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.client.registry.ClientRegistry;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.relauncher.*;
import org.lwjgl.input.Keyboard;

/**
 * Client side of every ItemGun: trigger, reload key, the weapon in the hand, ammunition on screen and the item picture
 * (its item model has to be "builtin/entity" with this renderer set on the item).
 */
@SideOnly(Side.CLIENT)
public final class GunClient {
    private static final KeyBinding RELOAD=new KeyBinding("key.archaiclib.reload",Keyboard.KEY_R,"key.categories.gameplay");
    /** Holds the trigger without the mouse: for controllers and tests. */
    public static boolean trigger;
    private static boolean ready,held;
    private static int wait;
    private static float kick;
    private static long shot,loaded,taken,lastLoaded;
    private static net.minecraft.item.Item last;
    private static final java.util.Map<net.minecraft.item.Item,HandView> VIEWS=new java.util.HashMap<>();

    /** Draws a gun in first person in its own way, such as with the arms of the original game. */
    public interface HandView {
        /**
         * The GL state is the hand pass: the camera is at the origin and looks down -z. Ages are in milliseconds since
         * the last shot, the start of the last reload and since the gun was taken in the hand.
         */
        void draw(ItemStack stack,long sinceShot,long sinceReload,long sinceTaken,float partial);
    }
    /** Ammunition and crosshair as the original game shows them; with one of these the vanilla crosshair is hidden. */
    public interface HudView {void draw(ItemStack stack,net.minecraft.client.gui.ScaledResolution screen,long sinceShot,float partial);}
    private static final java.util.Map<net.minecraft.item.Item,HudView> HUDS=new java.util.HashMap<>();
    public static void hud(net.minecraft.item.Item gun,HudView view) {HUDS.put(gun,view);}
    /** Runs with every shot of the player on this client. */
    public static java.util.function.Consumer<ItemStack> shotEffect;

    public static void view(net.minecraft.item.Item gun,HandView view) {VIEWS.put(gun,view);}

    public static void init() {
        if(ready)return;
        ready=true;
        ShellCasings.init();
        ClientRegistry.registerKeyBinding(RELOAD);
        MinecraftForge.EVENT_BUS.register(GunClient.class);
    }

    private static ItemStack gun() {
        EntityPlayerSP p=Minecraft.getMinecraft().player;
        return p!=null && p.getHeldItemMainhand().getItem() instanceof ItemGun?p.getHeldItemMainhand():ItemStack.EMPTY;
    }

    @SubscribeEvent public static void click(net.minecraftforge.client.event.MouseEvent e) {
        if(e.getButton()==0 && e.isButtonstate() && !gun().isEmpty())e.setCanceled(true);
    }

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent e) {
        if(e.phase!=TickEvent.Phase.END)return;
        Minecraft mc=Minecraft.getMinecraft();
        if(mc.world==null)return;
        kick*=0.6f;
        if(wait>0)wait-=3;
        ItemStack s=gun();
        net.minecraft.item.Item item=s.isEmpty()?null:s.getItem();
        long reloadEnd=s.hasTagCompound()?s.getTagCompound().getLong("loaded"):0;
        if(item!=last) {last=item;taken=Minecraft.getSystemTime();shot=loaded=0;}
        else if(reloadEnd!=lastLoaded && reloadEnd>mc.world.getTotalWorldTime()) {
            loaded=Minecraft.getSystemTime();
            GunSpec g=item==null?null:((ItemGun)item).spec;
            if(g!=null && g.revolver)for(int i=0;i<g.magazine;i++)casing(g,8+i/3);
        }
        lastLoaded=reloadEnd;
        int button=mc.gameSettings.keyBindAttack.getKeyCode();
        // the attack key may be a mouse button, which the cancelled event no longer presses
        boolean down=mc.currentScreen==null && !s.isEmpty() && (trigger || (button<0?org.lwjgl.input.Mouse.isButtonDown(button+100):Keyboard.isKeyDown(button)));
        if(!s.isEmpty()) {
            GunSpec g=((ItemGun)s.getItem()).spec;
            boolean reloading=reloadEnd>mc.world.getTotalWorldTime();
            boolean reload=RELOAD.isPressed();
            if(reload)GunNet.send(true);
            if(!reload && (!reloading || g.insert>0) && down && (g.automatic || !held) && wait<=0) {
                wait+=g.delay;
                GunNet.send(false);
                if(((ItemGun)s.getItem()).magazine(s)>0) {
                    kick=1;
                    shot=Minecraft.getSystemTime();
                    mc.player.rotationPitch-=g.kick*0.15f;
                    mc.player.rotationYaw+=(mc.player.getRNG().nextFloat()-0.5f)*g.kick*0.2f;
                    if(!g.revolver)casing(g,g.shellDelay);
                    if(shotEffect!=null)shotEffect.accept(s);
                }
            }
        }
        held=down;
    }

    private static void casing(GunSpec g,int delay) {
        if(g.shell!=null)ShellCasings.eject(g.shell,g.shellTexture,g.shellScale,g.shellSound,delay);
    }

    @SubscribeEvent public static void hand(RenderSpecificHandEvent e) {
        ItemStack s=gun();
        if(s.isEmpty())return;
        e.setCanceled(true);
        if(e.getHand()!=EnumHand.MAIN_HAND)return;
        HandView view=VIEWS.get(s.getItem());
        if(view!=null) {
            long now=Minecraft.getSystemTime();
            GlStateManager.pushMatrix();
            view.draw(s,now-shot,now-loaded,now-taken,e.getPartialTicks());
            GlStateManager.popMatrix();
            return;
        }
        GlStateManager.pushMatrix();
        GlStateManager.translate(0.36f,-0.34f-e.getEquipProgress()*0.6f,-0.72f+kick*0.08f);
        GlStateManager.rotate(kick*6,1,0,0);
        GlStateManager.rotate(92,0,1,0); // the muzzle of the model is +x
        draw(((ItemGun)s.getItem()).spec,0.075f,kick);
        GlStateManager.popMatrix();
    }

    private static void draw(GunSpec g,float scale,float back) {
        GlStateManager.scale(scale,scale,scale);
        GlStateManager.enableRescaleNormal();
        GlStateManager.disableCull();
        Minecraft.getMinecraft().getTextureManager().bindTexture(g.texture);
        BakedSkinRenderer.draw(g.model,0);
        if(g.moving!=null) {
            GlStateManager.translate(g.slide*back,0,0);
            BakedSkinRenderer.draw(g.moving,0);
        }
        GlStateManager.enableCull();
        GlStateManager.disableRescaleNormal();
    }

    @SubscribeEvent public static void crosshair(RenderGameOverlayEvent.Pre e) {
        if(e.getType()==RenderGameOverlayEvent.ElementType.CROSSHAIRS && Minecraft.getMinecraft().gameSettings.thirdPersonView==0
                && !gun().isEmpty() && HUDS.containsKey(gun().getItem()))e.setCanceled(true);
    }
    @SubscribeEvent public static void hud(RenderGameOverlayEvent.Post e) {
        if(e.getType()!=RenderGameOverlayEvent.ElementType.HOTBAR || gun().isEmpty())return;
        ItemStack s=gun();
        ItemGun g=(ItemGun)s.getItem();
        HudView own=HUDS.get(g);
        if(own!=null) {own.draw(s,e.getResolution(),Minecraft.getSystemTime()-shot,e.getPartialTicks());return;}
        String text=g.magazine(s)+" / "+g.reserve(s);
        Minecraft mc=Minecraft.getMinecraft();
        mc.fontRenderer.drawStringWithShadow(text,e.getResolution().getScaledWidth()-mc.fontRenderer.getStringWidth(text)-8,
                e.getResolution().getScaledHeight()-18,0xFFFFFF);
    }

    /**
     * The model in slots, hands and on the ground: its origin in the middle of the item, one unit a pixel, muzzle along
     * +x, up +y. The display block of the item model turns, sizes and centres it for each place.
     */
    public static final TileEntityItemStackRenderer ICON=new TileEntityItemStackRenderer() {
        @Override public void renderByItem(ItemStack s,float partial) {
            if(!(s.getItem() instanceof ItemGun g))return;
            GlStateManager.pushMatrix();
            GlStateManager.translate(0.5f,0.5f,0.5f);
            draw(g.spec,1/16f,0); // one unit of the model is one pixel of the item
            GlStateManager.popMatrix();
        }
    };
}
