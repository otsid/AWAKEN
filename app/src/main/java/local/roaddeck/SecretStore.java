package local.roaddeck;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import java.nio.charset.StandardCharsets;
import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * 使用 Android Keystore 中的 AES/GCM 密钥加密本机敏感配置。
 * 密文格式：v1:<iv-base64>:<ciphertext-base64>。
 */
final class SecretStore {
    private static final String ANDROID_KEYSTORE = "AndroidKeyStore";
    private static final String KEY_ALIAS = "roaddeck_secret_v1";
    private static final String PREFS_NAME = "roaddeck_secure_values";
    private static final String VERSION = "v1:";
    private static final int GCM_TAG_BITS = 128;

    private final SharedPreferences prefs;

    SecretStore(Context context) {
        prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    static boolean isProtected(String value) {
        return value != null && value.startsWith(VERSION);
    }

    private static final String WEB_KEY="map.amap.web.v1";
    boolean webKeySaved(){return isProtected(prefs.getString(WEB_KEY,null));}
    private static final String WEB_VERIFIED=WEB_KEY+".verified";
    boolean webVerified(){return prefs.getBoolean(WEB_VERIFIED,false);}
    void webVerified(boolean verified){prefs.edit().putBoolean(WEB_VERIFIED,verified).apply();}
    String webKey(){return get(WEB_KEY);}
    void saveWebKey(String value) throws Exception {
        SharedPreferences.Editor edit=prefs.edit().remove(WEB_VERIFIED);
        if(value==null)edit.remove(WEB_KEY);
        else edit.putString(WEB_KEY,seal(WEB_KEY,value));
        if(!edit.commit())throw new java.io.IOException();
    }

    boolean has(String key) {
        String value = get(key);
        return value != null && !value.isEmpty();
    }

    void put(String key, String plain) throws Exception {
        if (plain == null || plain.isEmpty()) {
            remove(key);
            return;
        }
        prefs.edit().putString(key, seal(key, plain)).apply();
    }

    // Vehicle credentials are stored independently and authenticated against their slot.
    private static String slot(String brand) { return "vehicle.oauth." + brand; }

    static String primarySlot(String brand) { return "vehicle.oauth.primary." + brand; }

    boolean imported(String brand) { return isProtected(prefs.getString(slot(brand), null)); }

    // This slot is authenticated by seal/unseal. It is not part of any import or export.
    private static final String ZEEHO_KEYS="vehicle.oauth.zeeho.keys";
    ZeehoCloud.Keys zeehoKeys(String vin){
        String raw=get(ZEEHO_KEYS);
        if(raw==null)return null;
        String[] parts=raw.split("\n",-1);
        if(parts.length!=3||!parts[0].equals(vin))return null;
        return ZeehoCloud.Keys.supplied(parts[1],parts[2]);
    }
    void clearZeeho(){
        prefs.edit().remove("zeeho.vin").remove("zeeho.token").remove(ZEEHO_KEYS).apply();
    }
    void saveLocalVin(String value) throws Exception {
        saveLocalVin(value,false);
    }
    void saveLocalVin(String value,boolean disconnect) throws Exception {
        String vin=VehicleInput.vin(value);
        if(vin.isEmpty())throw new java.io.IOException();
        SharedPreferences.Editor edit=prefs.edit().putString("zeeho.vin",seal("zeeho.vin",vin));
        if(disconnect||!vin.equals(get("zeeho.vin")))edit.remove("zeeho.token").remove(ZEEHO_KEYS);
        if(!edit.commit())throw new java.io.IOException();
    }

    void saveZeeho(VehicleToken token,ZeehoCloud.Keys keys) throws Exception {
        String vin=token.zeehoField("vin"),access=token.zeehoField("access_token");
        if(keys!=null&&!keys.accepts(access))throw new java.io.IOException();
        SharedPreferences.Editor edit=prefs.edit().putString("zeeho.vin",seal("zeeho.vin",vin))
                .putString("zeeho.token",seal("zeeho.token",access));
        if(keys!=null)edit.putString(ZEEHO_KEYS,seal(ZEEHO_KEYS,vin+"\n"+keys.id+"\n"+keys.secret));
        else edit.remove(ZEEHO_KEYS);
        if(!edit.commit())throw new java.io.IOException();
    }
    void saveImport(VehicleToken token) throws Exception {
        if (VehicleToken.ZEEHO.equals(token.brand)) {
            saveZeeho(token,null);
            return;
        }
        String key = slot(token.brand);
        if (!prefs.edit().putString(key, seal(key, token.encoded())).remove(primarySlot(token.brand)).commit())
            throw new java.io.IOException();
    }

    boolean clearImport(String brand) { return prefs.edit().remove(slot(brand)).remove(primarySlot(brand)).commit(); }

    VehicleToken loadImport(String brand) throws Exception {
        String plain = get(slot(brand));
        if (plain == null) return null;
        VehicleToken token = VehicleToken.parse(plain);
        return brand.equals(token.brand) ? token : null;
    }

    String seal(String key, String plain) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, key());
        if (WEB_KEY.equals(key) || key.startsWith("vehicle.oauth.") || key.startsWith("rides.")) cipher.updateAAD(key.getBytes(StandardCharsets.UTF_8));
        byte[] iv = cipher.getIV();
        byte[] encrypted = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));
        return VERSION
                + Base64.encodeToString(iv, Base64.NO_WRAP) + ":"
                + Base64.encodeToString(encrypted, Base64.NO_WRAP);
    }

    String get(String key) {
        return unseal(key,prefs.getString(key,null));
    }

    String unseal(String key,String stored) {
        if (!isProtected(stored)) return null;

        String[] parts = stored.split(":", 3);
        if (parts.length != 3) return null;
        try {
            byte[] iv = Base64.decode(parts[1], Base64.NO_WRAP);
            byte[] encrypted = Base64.decode(parts[2], Base64.NO_WRAP);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(GCM_TAG_BITS, iv));
            if (WEB_KEY.equals(key) || key.startsWith("vehicle.oauth.") || key.startsWith("rides.")) cipher.updateAAD(key.getBytes(StandardCharsets.UTF_8));
            return new String(cipher.doFinal(encrypted), StandardCharsets.UTF_8);
        } catch (Exception ignored) {
            return null;
        }
    }

    void remove(String key) {
        prefs.edit().remove(key).apply();
    }

    private static synchronized SecretKey key() throws Exception {
        KeyStore keyStore = KeyStore.getInstance(ANDROID_KEYSTORE);
        keyStore.load(null);
        if (keyStore.containsAlias(KEY_ALIAS)) {
            return (SecretKey) keyStore.getKey(KEY_ALIAS, null);
        }

        KeyGenerator generator = KeyGenerator.getInstance(
                KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE);
        generator.init(new KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build());
        return generator.generateKey();
    }
}
