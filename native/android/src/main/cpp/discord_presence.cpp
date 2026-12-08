#include <jni.h>
#include <string.h>
#include <android/log.h>
#include <cdiscord.h>
// All SDK calls belong to the Java presence worker. No OpenXR/EGL/SDL dependencies.
namespace {
Discord_Client client{};bool active=false;int lastResult=-1;
Discord_String text(const char* v){return {reinterpret_cast<uint8_t*>(const_cast<char*>(v)),strlen(v)};}
void result(Discord_ClientResult* value,void*){
    const int ok=Discord_ClientResult_Successful(value)?1:0;
    if(ok!=lastResult){__android_log_write(ANDROID_LOG_INFO,"SPUDZWARE-Discord",ok?"Mobile presence accepted":"Mobile presence unavailable; Discord must be installed and signed in");lastResult=ok;}
}
}
extern "C" JNIEXPORT void JNICALL Java_net_spudzware_launcher_mobile_PhoneDiscordPresence_nativeCreate(JNIEnv*,jclass){
    if(active)return;Discord_Client_Init(&client);active=true;Discord_Client_SetEngineManagedAudioSession(&client,true);Discord_Client_SetApplicationId(&client,1372412142082457712ULL);
}
extern "C" JNIEXPORT void JNICALL Java_net_spudzware_launcher_mobile_PhoneDiscordPresence_nativePublish(JNIEnv*,jclass,jboolean playing){
    if(!active)return;Discord_Activity activity{};Discord_Activity_Init(&activity);Discord_Activity_SetType(&activity,Discord_ActivityTypes_Playing);
    Discord_Activity_SetName(&activity,text("SPUDZWARE Mobile"));auto details=text("Minecraft launcher"),state=text(playing?"Playing Minecraft":"Using the launcher");
    Discord_Activity_SetDetails(&activity,&details);Discord_Activity_SetState(&activity,&state);Discord_Client_UpdateRichPresence(&client,&activity,result,nullptr,nullptr);Discord_Activity_Drop(&activity);
}
extern "C" JNIEXPORT void JNICALL Java_net_spudzware_launcher_mobile_PhoneDiscordPresence_nativePump(JNIEnv*,jclass){if(active)Discord_RunCallbacks();}
extern "C" JNIEXPORT void JNICALL Java_net_spudzware_launcher_mobile_PhoneDiscordPresence_nativeClose(JNIEnv*,jclass){
    if(!active)return;Discord_Client_ClearRichPresence(&client);Discord_RunCallbacks();Discord_Client_Drop(&client);active=false;lastResult=-1;
}
