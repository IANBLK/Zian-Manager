package com.ianblk.zianmanager;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.*;

public final class ManagerNetwork {
    private ManagerNetwork(){}
    public record Request(String section,String id) implements CustomPacketPayload {
        public static final Type<Request> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath("zianmanager","request"));
        public static final StreamCodec<RegistryFriendlyByteBuf,Request> CODEC=new StreamCodec<>(){
            public Request decode(RegistryFriendlyByteBuf b){return new Request(b.readUtf(16),b.readUtf(128));}
            public void encode(RegistryFriendlyByteBuf b,Request v){b.writeUtf(v.section,16);b.writeUtf(v.id,128);}
        };
        public Type<Request> type(){return TYPE;}
    }
    public record Action(UUID token,String operation,String json) implements CustomPacketPayload {
        public static final Type<Action> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath("zianmanager","action"));
        public static final StreamCodec<RegistryFriendlyByteBuf,Action> CODEC=new StreamCodec<>(){
            public Action decode(RegistryFriendlyByteBuf b){return new Action(b.readUUID(),b.readUtf(32),b.readUtf(32768));}
            public void encode(RegistryFriendlyByteBuf b,Action v){b.writeUUID(v.token);b.writeUtf(v.operation,32);b.writeUtf(v.json,32768);}
        };
        public Type<Action> type(){return TYPE;}
    }
    public record View(String json) implements CustomPacketPayload {
        public static final Type<View> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath("zianmanager","view"));
        public static final StreamCodec<RegistryFriendlyByteBuf,View> CODEC=new StreamCodec<>(){
            public View decode(RegistryFriendlyByteBuf b){return new View(b.readUtf(131072));}
            public void encode(RegistryFriendlyByteBuf b,View v){b.writeUtf(v.json,131072);}
        };
        public Type<View> type(){return TYPE;}
    }
    public record Timer(boolean visible,boolean unlimited,long remaining,int x,int y,String title) implements CustomPacketPayload {
        public static final Type<Timer> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath("zianmanager","timer"));
        public static final StreamCodec<RegistryFriendlyByteBuf,Timer> CODEC=new StreamCodec<>(){public Timer decode(RegistryFriendlyByteBuf b){return new Timer(b.readBoolean(),b.readBoolean(),b.readLong(),b.readInt(),b.readInt(),b.readUtf(64));}public void encode(RegistryFriendlyByteBuf b,Timer v){b.writeBoolean(v.visible);b.writeBoolean(v.unlimited);b.writeLong(v.remaining);b.writeInt(v.x);b.writeInt(v.y);b.writeUtf(v.title,64);}};
        public Type<Timer> type(){return TYPE;}
    }
    /** Mapa completo uuid->apodo para que el cliente dibuje el apodo sobre la cabeza. 16+36 caracteres por entrada: 20.000 apodos caben de sobra bajo 1 MB. */
    public record Nicks(Map<UUID,String> map) implements CustomPacketPayload {
        public static final Type<Nicks> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath("zianmanager","nicks"));
        public static final StreamCodec<RegistryFriendlyByteBuf,Nicks> CODEC=new StreamCodec<>(){
            public Nicks decode(RegistryFriendlyByteBuf b){return new Nicks(read(b));}
            public void encode(RegistryFriendlyByteBuf b,Nicks v){write(b,v.map);}
        };
        public static void write(net.minecraft.network.FriendlyByteBuf b,Map<UUID,String> map){var list=com.ianblk.zianmanager.nick.NickWire.capped(map);b.writeVarInt(list.size());for(var e:list){b.writeUUID(e.getKey());b.writeUtf(e.getValue(),16);}}
        public static Map<UUID,String> read(net.minecraft.network.FriendlyByteBuf b){int n=b.readVarInt();if(n>com.ianblk.zianmanager.nick.NickWire.MAX||n<0)throw new IllegalArgumentException("demasiados apodos");var out=new HashMap<UUID,String>();for(int i=0;i<n;i++)out.put(b.readUUID(),b.readUtf(16));return out;}
        public Type<Nicks> type(){return TYPE;}
    }
    /** Skin propia del catálogo: el cliente la pide por id+hash cuando la necesita. */
    public record SkinEntry(String id,String name,boolean slim,String sha,boolean approved){}
    public record SkinCatalog(List<SkinEntry> list) implements CustomPacketPayload {
        public static final Type<SkinCatalog> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath("zianmanager","skin_catalog"));
        public static final StreamCodec<RegistryFriendlyByteBuf,SkinCatalog> CODEC=new StreamCodec<>(){
            public SkinCatalog decode(RegistryFriendlyByteBuf b){int n=b.readVarInt();if(n<0||n>SkinRuntime.MAX_CATALOG)throw new IllegalArgumentException("demasiadas skins");var out=new ArrayList<SkinEntry>();for(int i=0;i<n;i++)out.add(new SkinEntry(b.readUtf(48),b.readUtf(32),b.readBoolean(),b.readUtf(64),b.readBoolean()));return new SkinCatalog(out);}
            public void encode(RegistryFriendlyByteBuf b,SkinCatalog v){b.writeVarInt(v.list.size());for(var e:v.list){b.writeUtf(e.id,48);b.writeUtf(e.name,32);b.writeBoolean(e.slim);b.writeUtf(e.sha,64);b.writeBoolean(e.approved);}}
        };
        public Type<SkinCatalog> type(){return TYPE;}
    }
    /** El PNG de una skin (máximo 64 KB; el servidor lo comprueba también al recibirlo). */
    public record SkinData(String id,String sha,byte[] data) implements CustomPacketPayload {
        public static final Type<SkinData> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath("zianmanager","skin_data"));
        public static final StreamCodec<RegistryFriendlyByteBuf,SkinData> CODEC=new StreamCodec<>(){
            public SkinData decode(RegistryFriendlyByteBuf b){return new SkinData(b.readUtf(48),b.readUtf(64),b.readByteArray(com.ianblk.zianmanager.skin.SkinValidator.MAX_BYTES));}
            public void encode(RegistryFriendlyByteBuf b,SkinData v){b.writeUtf(v.id,48);b.writeUtf(v.sha,64);b.writeByteArray(v.data);}
        };
        public Type<SkinData> type(){return TYPE;}
    }
    public record SkinRequest(String id,String sha) implements CustomPacketPayload {
        public static final Type<SkinRequest> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath("zianmanager","skin_request"));
        public static final StreamCodec<RegistryFriendlyByteBuf,SkinRequest> CODEC=new StreamCodec<>(){
            public SkinRequest decode(RegistryFriendlyByteBuf b){return new SkinRequest(b.readUtf(48),b.readUtf(64));}
            public void encode(RegistryFriendlyByteBuf b,SkinRequest v){b.writeUtf(v.id,48);b.writeUtf(v.sha,64);}
        };
        public Type<SkinRequest> type(){return TYPE;}
    }
    /** Subida por archivo de un OP: el servidor comprueba permiso, tamaño y contenido. */
    public record SkinUpload(String name,boolean slim,byte[] data) implements CustomPacketPayload {
        public static final Type<SkinUpload> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath("zianmanager","skin_upload"));
        public static final StreamCodec<RegistryFriendlyByteBuf,SkinUpload> CODEC=new StreamCodec<>(){
            public SkinUpload decode(RegistryFriendlyByteBuf b){return new SkinUpload(b.readUtf(32),b.readBoolean(),b.readByteArray(com.ianblk.zianmanager.skin.SkinValidator.MAX_BYTES));}
            public void encode(RegistryFriendlyByteBuf b,SkinUpload v){b.writeUtf(v.name,32);b.writeBoolean(v.slim);b.writeByteArray(v.data);}
        };
        public Type<SkinUpload> type(){return TYPE;}
    }
    public static void sendSkinCatalog(ServerPlayer player,List<SkinEntry> list){if(player.connection.hasChannel(SkinCatalog.TYPE))PacketDistributor.sendToPlayer(player,new SkinCatalog(list));}
    public static void sendSkinData(ServerPlayer player,String id,String sha,byte[] data){if(player.connection.hasChannel(SkinData.TYPE))PacketDistributor.sendToPlayer(player,new SkinData(id,sha,data));}
    /** Si el cliente no tiene el canal, no se envía y no falla. */
    public static void sendNicks(ServerPlayer player,Map<UUID,String> map){if(player.connection.hasChannel(Nicks.TYPE))PacketDistributor.sendToPlayer(player,new Nicks(map));}
    public static void sendTimer(ServerPlayer player,Timer data){PacketDistributor.sendToPlayer(player,data);}
    public static void register(IEventBus bus){bus.addListener((RegisterPayloadHandlersEvent event)->{
        var channel=event.registrar("manager21");
        channel.playToServer(Request.TYPE,Request.CODEC,(v,c)->c.enqueueWork(()->{if(c.player() instanceof ServerPlayer player){if(v.section.equals("my_rewards"))PersonalRewards.open(player);else ManagerRuntime.get().request(player,v.section,v.id);}}));
        channel.playToServer(Action.TYPE,Action.CODEC,(v,c)->c.enqueueWork(()->{if(c.player() instanceof ServerPlayer player){if(NpcTrading.handles(player,v.token))NpcTrading.get().action(player,v);else if(PersonalRewards.handles(player,v.token))PersonalRewards.claim(player,v.token,v.operation,v.json);else ManagerRuntime.get().action(player,v);}}));
        channel.playToClient(Timer.TYPE,Timer.CODEC,(v,c)->c.enqueueWork(()->com.ianblk.zianmanager.client.DungeonTimerHud.accept(v)));
        channel.playToClient(Nicks.TYPE,Nicks.CODEC,(v,c)->c.enqueueWork(()->com.ianblk.zianmanager.client.NickClient.accept(v.map())));
        channel.playToServer(SkinRequest.TYPE,SkinRequest.CODEC,(v,c)->c.enqueueWork(()->{if(c.player() instanceof ServerPlayer player)SkinRuntime.request(player,v.id,v.sha);}));
        channel.playToServer(SkinUpload.TYPE,SkinUpload.CODEC,(v,c)->c.enqueueWork(()->{if(c.player() instanceof ServerPlayer player)SkinRuntime.upload(player,v);}));
        channel.playToClient(SkinCatalog.TYPE,SkinCatalog.CODEC,(v,c)->c.enqueueWork(()->com.ianblk.zianmanager.client.SkinClient.catalog(v.list())));
        channel.playToClient(SkinData.TYPE,SkinData.CODEC,(v,c)->c.enqueueWork(()->com.ianblk.zianmanager.client.SkinClient.data(v.id(),v.sha(),v.data())));
        channel.playToClient(View.TYPE,View.CODEC,(v,c)->c.enqueueWork(()->com.ianblk.zianmanager.client.ManagerClient.accept(v.json)));
    });}
    public static void send(ServerPlayer player,String json){PacketDistributor.sendToPlayer(player,new View(json));}
}
