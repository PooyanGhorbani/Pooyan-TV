package com.pooyan.namakadetv;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import android.util.Log;
import java.security.KeyStore;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Access token encrypted by an app-specific, non-exportable Android Keystore key.
 *
 * v0.9.0: when the Keystore entry is lost or invalidated (factory reset of the secure element,
 * OS update, restored backup, corrupted blob) the unusable ciphertext is discarded, a flag is set
 * and {@link #needsReentry()} tells the UI to ask for the code again. Nothing else is touched:
 * profiles, history and every other preference are preserved.
 */
public final class ResolverSecretStore {
    private static final String TAG = "ResolverSecretStore";
    private static final String ALIAS="pooyan_resolver_token_v1", SLOT="ai_access_encrypted", INVALID="ai_access_needs_reentry";
    private final SharedPreferences prefs;
    public ResolverSecretStore(SharedPreferences p){prefs=p;}

    private SecretKey key() throws Exception {
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);
        if(ks.containsAlias(ALIAS)){
            java.security.Key existing=ks.getKey(ALIAS,null);
            if(existing instanceof SecretKey)return (SecretKey)existing;
            ks.deleteEntry(ALIAS);                       // wrong type or unreadable entry: recreate
        }
        KeyGenerator generator=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return generator.generateKey();
    }

    /** True when a stored code could not be decrypted any more and must be typed in again. */
    public boolean needsReentry(){return prefs.getBoolean(INVALID,false);}

    /** Drops only the unusable code material and remembers that the user has to re-enter it. */
    private void invalidate(Exception cause){
        Log.w(TAG,"Stored access code is unusable; asking for re-entry",cause);
        // Do not delete the shared encryption key because only this profile's ciphertext may be corrupt.
        prefs.edit().remove(SLOT).remove("ai_access_code").putBoolean(INVALID,true).apply();
    }

    public boolean save(String token){
        try{
            Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,key());
            String value=Base64.encodeToString(c.getIV(),Base64.NO_WRAP)+":"+Base64.encodeToString(c.doFinal(token.getBytes(java.nio.charset.StandardCharsets.UTF_8)),Base64.NO_WRAP);
            return prefs.edit().putString(SLOT,value).remove("ai_access_code").remove(INVALID).commit();
        }catch(Exception e){Log.w(TAG,"Could not save the access code",e);return false;}
    }

    public String get(){
        try{
            String value=prefs.getString(SLOT,"");
            if(value.isEmpty()){
                String legacy=prefs.getString("ai_access_code","");
                return !legacy.isEmpty()&&save(legacy)?legacy:"";
            }
            String[] parts=value.split(":",2);
            if(parts.length!=2){invalidate(new IllegalStateException("malformed blob"));return "";}
            Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,Base64.decode(parts[0],Base64.NO_WRAP)));
            return new String(c.doFinal(Base64.decode(parts[1],Base64.NO_WRAP)),java.nio.charset.StandardCharsets.UTF_8);
        }catch(Exception e){
            // KeyPermanentlyInvalidatedException, UnrecoverableKeyException, AEADBadTagException, ProviderException, ...
            invalidate(e);return "";
        }
    }
}
