import java.io.*;
import java.lang.reflect.*;
import java.net.*;
import java.security.Principal;
import java.security.cert.Certificate;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import javax.net.ssl.HttpsURLConnection;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;

/** Test-only scenarios in the normal Minecraft client thread. No protected body is
 * replaced. HTTPS I/O uses in-memory responses for synthetic Discord identities. */
public final class ProductScenarios {
    static final Properties mapping=new Properties();
    static final String TEN="dev.tenacity.Tenacity", BOOT="dev.tenacity.bootstrap.ProtectedLaunch";
    static final String MC="net.minecraft.client.Minecraft", WORLD="net.minecraft.world.World", PLAYER="net.minecraft.entity.Entity";
    static Object mc() throws Exception { return invoke(null,MC,"getMinecraft"); }
    static Object player() throws Exception { return get(mc(),MC,"thePlayer"); }
    static int ticks() throws Exception { return ((Number)get(player(),PLAYER,"ticksExisted")).intValue(); }
    static void screenshot(String name) throws Exception { Object mc=mc(); invoke(null,"net.minecraft.util.ScreenShotHelper","saveScreenshot",get(mc,MC,"mcDataDir"),name,get(mc,MC,"displayWidth"),get(mc,MC,"displayHeight"),invoke(mc,MC,"getFramebuffer")); }
    static final String ACCOUNT="dev.tenacity.external.discord.DiscordAccount";
    static Object client;
    static int state;
    static String response;
    static int status=200;
    static int imageStatus=200;
    static final AtomicInteger requests=new AtomicInteger(), images=new AtomicInteger();
    static byte[] png;
    static long worldStart;
    static long menuStart;
    static int capturedTick;

    static Class<?> type(String name) throws Exception { return Class.forName(mapping.getProperty("C."+name,name)); }
    static Object get(Object object,String owner,String name) throws Exception {
        Field f=type(owner).getDeclaredField(mapping.getProperty("F."+owner+"."+name,name)); f.setAccessible(true); return f.get(object);
    }
    static void put(Object object,String owner,String name,Object value) throws Exception {
        Field f=type(owner).getDeclaredField(mapping.getProperty("F."+owner+"."+name,name)); f.setAccessible(true); f.set(object,value);
    }
    static Object invoke(Object object,String owner,String name,Object... args) throws Exception {
        String mapped=mapping.getProperty("M."+owner+"."+name+"."+args.length,name);
        Method match=null;
        for(Method m:type(owner).getDeclaredMethods())if(m.getName().equals(mapped) && m.getParameterTypes().length==args.length) {
            if(match!=null)throw new AssertionError("Ambiguous scenario method "+owner+"."+name); match=m;
        }
        if(match==null)throw new NoSuchMethodException(owner+"."+name); match.setAccessible(true);
        try { return match.invoke(object,args); } catch(InvocationTargetException e) {
            if(e.getCause() instanceof Exception)throw (Exception)e.getCause(); throw e;
        }
    }
    static void require(boolean condition,String message) { if(!condition)throw new AssertionError(message); }
    static void pass(String message) { System.out.println("P0P1_SCENARIO PASS "+message); }
    public static void signal(String event) {
        if(System.getProperty("p0p1.scenarios")==null)return;
        try {
            if(event.equals("EXIT CustomMainMenu.drawScreen") && state==0) {
                if(menuStart==0)menuStart=System.nanoTime();
                if(System.nanoTime()-menuStart<2000000000L)return;
                state=1; setup(); menu(); state=2;
                worldStart=System.nanoTime();
                String ws="net.minecraft.world.WorldSettings", gt=ws+"$GameType", wt="net.minecraft.world.WorldType";
                Object settings=type(ws).getConstructor(long.class,type(gt),boolean.class,boolean.class,type(wt)).newInstance(42L,get(null,gt,"CREATIVE"),true,false,get(null,wt,"FLAT"));
                invoke(mc(),MC,"launchIntegratedServer","P0P1Validation","P0P1Validation",settings);
            } else if(event.equals("EXIT Minecraft.runTick") && state==2) {
                Object mc=mc();
                if(get(mc,MC,"theWorld")!=null && player()!=null && ticks()>20) {
                    state=3; world(); capturedTick=ticks();
                } else if(System.nanoTime()-worldStart>90000000000L)throw new AssertionError("world timeout");
            } else if(event.equals("EXIT Minecraft.runTick") && state==3 && ticks()-capturedTick>=20) {
                screenshot("world.png");
                state=4;pass("ALL");
            }
        } catch(Throwable e) { state=-1; e.printStackTrace(); System.out.println("P0P1_SCENARIO FAILED "+e.getClass().getName()); }
    }
    static void setup() throws Exception {
        try(InputStream in=new FileInputStream(System.getProperty("p0p1.scenarios"))) { mapping.load(in); }
        client=get(null,TEN,"INSTANCE");
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(64,64,BufferedImage.TYPE_INT_ARGB),"png",out); png=out.toByteArray();
        URL.setURLStreamHandlerFactory(new URLStreamHandlerFactory() {
            public URLStreamHandler createURLStreamHandler(String protocol) {
                return (protocol.equals("https") || protocol.equals("http")) ? new URLStreamHandler() {
                    protected URLConnection openConnection(URL url) throws IOException { return connection(url); }
                    protected URLConnection openConnection(URL url,java.net.Proxy proxy) throws IOException { return connection(url); }
                } : null;
            }
        });
    }
    static URLConnection connection(URL url) throws IOException {
        if(!url.getHost().equals("api.senoe.win") && !url.getHost().equals("cdn.discordapp.com"))
            throw new IOException("isolated scenario rejects external HTTPS");
        final boolean image=url.getHost().equals("cdn.discordapp.com");
        String expected=url.toExternalForm();
        require(expected.equals("https://api.senoe.win/discord/user/123456789") ||
            expected.equals("https://cdn.discordapp.com/avatars/123456789/fixture-avatar.png?size=64") ||
            expected.equals("https://cdn.discordapp.com/banners/123456789/fixture-banner.png?size=256"),"constructed fixture URL");
        final byte[] body=image ? png : response.getBytes("UTF-8"); final int code=image?imageStatus:status;
        if(image)images.incrementAndGet(); else requests.incrementAndGet();
        return new HttpsURLConnection(url) {
            public void connect() {} public void disconnect() {} public boolean usingProxy(){return false;}
            public int getResponseCode(){return code;}
            public InputStream getInputStream() throws IOException { if(code>=400)throw new FileNotFoundException("fixture HTTP "+code); return new ByteArrayInputStream(body); }
            public String getCipherSuite(){return "fixture";} public Certificate[] getLocalCertificates(){return null;}
            public Certificate[] getServerCertificates(){return null;}
            public Principal getPeerPrincipal(){return null;} public Principal getLocalPrincipal(){return null;}
        };
    }
    static Object download(String id,String json,int code) throws Exception {
        Object account=invoke(client,TEN,"getIntentAccount");
        put(account,"dev.tenacity.external.intent.api.account.IntentAccount","discord_id",id);
        response=json;status=code;invoke(null,BOOT,"downloadDiscordImages");return invoke(client,TEN,"getDiscordAccount");
    }
    static void image(Object account,String field) throws Exception {
        image(account,field,true);
    }
    static void image(Object account,String field,boolean expected) throws Exception {
        Object resource=get(account,ACCOUNT,field);
        require(resource!=null,"missing "+field);
        Object manager=invoke(mc(),MC,"getTextureManager");
        Object texture=invoke(manager,"net.minecraft.client.renderer.texture.TextureManager","getTexture",resource);
        String td="net.minecraft.client.renderer.ThreadDownloadImageData";
        for(int i=0;i<100 && get(texture,td,"imageFound")==null;i++)Thread.sleep(20);
        require(Boolean.valueOf(expected).equals(get(texture,td,"imageFound")),"PNG result "+field);
        invoke(texture,"net.minecraft.client.renderer.texture.AbstractTexture","getGlTextureId"); // upload using the actual GL texture path
    }
    static void menu() throws Exception {
        require(invoke(client,TEN,"getVersion").toString().startsWith("5.15"),"version");
        Object manager=invoke(client,TEN,"getModuleManager");
        List<?> modules=(List<?>)invoke(manager,"dev.tenacity.module.ModuleManager","getModules");
        SortedSet<String> names=new TreeSet<String>();
        for(Object module:modules) {
            String name=(String)invoke(module,"dev.tenacity.module.Module","getName");
            require(name!=null && !name.isEmpty(),"module name"); names.add(name);
            require(invoke(module,"dev.tenacity.module.Module","getDescription")!=null,"module description");
        }
        require(modules.size()>50 && names.contains("KillAura"),"module registry");
        byte[] hash=java.security.MessageDigest.getInstance("SHA-256").digest(names.toString().getBytes("UTF-8"));
        StringBuilder hex=new StringBuilder();for(byte b:hash)hex.append(String.format("%02x",b&255));
        pass("modules="+modules.size()+" names="+hex);
        Object sentinel=type(ACCOUNT).newInstance(); invoke(client,TEN,"setDiscordAccount",sentinel);
        require(download("","{}",200)==sentinel && requests.get()==0,"empty Discord ID"); pass("discord-empty");
        require(download(null,"{}",200)==sentinel && requests.get()==0,"null Discord ID");pass("discord-null-id");
        Object full=download("123456789","{\"avatar\":\"fixture-avatar\",\"banner\":\"fixture-banner\"}",200);
        require(full!=sentinel,"Discord success account");image(full,"discordAvatar");image(full,"discordBanner");
        require(images.get()==2,"image request count");pass("discord-avatar-banner-png");
        Object color=download("123456789","{\"avatar\":\"fixture-avatar\",\"banner\":null,\"banner_color\":\"#abcdef\"}",200);
        image(color,"discordAvatar");require("abcdef".equals(get(color,ACCOUNT,"bannerColor")),"banner color");pass("discord-banner-color");
        require(download("123456789","{\"avatar\":null}",200)==color,"null avatar returns");pass("discord-null-avatar");
        require(download("123456789","{}",503)==color,"HTTP error preserves account");pass("discord-http-error");
        require(download("123456789","{}",304)==color,"non-200 response preserves account");pass("discord-non-200");
        boolean malformed=false;try{download("123456789","{broken",200);}catch(Exception expected){malformed=true;}
        require(malformed && invoke(client,TEN,"getDiscordAccount")==color,"malformed JSON");pass("discord-json-error");
        imageStatus=404;Object failedImage=download("123456789","{\"avatar\":\"fixture-avatar\"}",200);
        image(failedImage,"discordAvatar",false);imageStatus=200;pass("discord-image-error");
        Object blank=download("123456789","{\"banner\":null,\"banner_color\":null}",200);
        require("000000".equals(get(blank,ACCOUNT,"bannerColor")),"default color");pass("discord-default-color");
        Object account=invoke(client,TEN,"getIntentAccount");put(account,"dev.tenacity.external.intent.api.account.IntentAccount","discord_id","");
        screenshot("menu.png");
    }
    static void world() throws Exception {
        Object mc=mc(), world=get(mc,MC,"theWorld"), player=player();
        require(Boolean.TRUE.equals(invoke(mc,MC,"isIntegratedServerRunning")),"integrated world");
        invoke(player,PLAYER,"setPosition",10D,4D,10D);
        for(String axis:new String[]{"motionX","motionY","motionZ"})put(player,PLAYER,axis,0D);
        Object target=type("net.minecraft.entity.passive.EntityPig").getConstructor(type(WORLD)).newInstance(world);
        double x=((Number)get(player,PLAYER,"posX")).doubleValue(), y=((Number)get(player,PLAYER,"posY")).doubleValue(), z=((Number)get(player,PLAYER,"posZ")).doubleValue()+3;
        invoke(target,PLAYER,"setPosition",x,y,z);
        require(Boolean.TRUE.equals(invoke(world,WORLD,"spawnEntityInWorld",target)),"spawn training target");
        String controller="dev.tenacity.module.impl.combat.killaura.helper.SilentRotationController";
        Constructor<?> ctor=type(controller).getDeclaredConstructor(Random.class);ctor.setAccessible(true);
        Object rotation=type("dev.tenacity.component.rotation.RotationController$Rotation").getConstructor(float.class,float.class).newInstance(0F,0F);
        Object value=invoke(ctor.newInstance(new Random(1234)),controller,"update",target,type("net.minecraft.util.Vec3").getConstructor(double.class,double.class,double.class).newInstance(x,y+1,z),rotation,90F,false);
        float yaw=((Number)invoke(value,"dev.tenacity.component.rotation.RotationController$Rotation","getYaw")).floatValue();
        float pitch=((Number)invoke(value,"dev.tenacity.component.rotation.RotationController$Rotation","getPitch")).floatValue();
        require(Float.isFinite(yaw) && Float.isFinite(pitch) && Math.abs(pitch)<=90 && (yaw!=0 || pitch!=0),"rotation result");
        pass("world-rotation yawBits="+Float.floatToIntBits(yaw)+" pitchBits="+Float.floatToIntBits(pitch));
        final AtomicInteger calls=new AtomicInteger(),others=new AtomicInteger();
        final AtomicReference<Object> expectedEvent=new AtomicReference<Object>();
        String protocolType="dev.tenacity.event.EventProtocol";
        Object protocol=invoke(client,TEN,"getEventProtocol");
        Class<?> listener=type("dev.tenacity.event.EventListener");
        Object proxy=java.lang.reflect.Proxy.newProxyInstance(listener.getClassLoader(),new Class<?>[]{listener},new InvocationHandler(){
            public Object invoke(Object p,Method method,Object[] args){
                String name=method.getName();
                if(name.equals("equals"))return p==args[0]; if(name.equals("hashCode"))return System.identityHashCode(p);
                if(method.getReturnType()==int.class)return 0;if(method.getReturnType()==boolean.class)return true;
                if(method.getReturnType()==void.class){
                    if(args!=null && args.length==1 && args[0]==expectedEvent.get())calls.incrementAndGet();
                    else others.incrementAndGet();
                    return null;
                }return "scenario-listener";
            }
        });
        int before=((List<?>)get(protocol,protocolType,"listeners")).size();
        invoke(protocol,protocolType,"register",proxy);invoke(protocol,protocolType,"register",proxy);
        require(((List<?>)get(protocol,protocolType,"listeners")).size()==before+1,"listener idempotence");
        Object tick=type("dev.tenacity.event.impl.game.TickEvent").getConstructor(int.class).newInstance(123);
        expectedEvent.set(tick);
        invoke(protocol,protocolType,"handleEvent",tick);require(calls.get()==1,"listener dispatch count="+calls.get());
        System.out.println("P0P1_SCENARIO INFO backgroundListenerEvents="+others.get());
        invoke(protocol,protocolType,"unregister",proxy);require(((List<?>)get(protocol,protocolType,"listeners")).size()==before,"listener cleanup");pass("listener-register-dispatch-unregister");
        Object config=invoke(client,TEN,"getConfigManager");String configType="dev.tenacity.config.ConfigManager";
        String json=(String)invoke(config,configType,"serialize");require(json.length()>100,"config serialization");
        require(Boolean.TRUE.equals(invoke(config,configType,"saveConfig","P0P1Validation",json)),"config write");
        File file=new File((File)get(mc,MC,"mcDataDir"),"Tenacity/Configs/P0P1Validation.json");
        String saved=new String(java.nio.file.Files.readAllBytes(file.toPath()),"UTF-8");
        require(saved.equals(json),"config disk contents");
        require(Boolean.TRUE.equals(invoke(config,configType,"loadConfig",saved,true)),"config read");pass("config-save-load");
    }
}
