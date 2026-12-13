#include <jni.h>
#include <android/log.h>
#include <pthread.h>
#include <string.h>
#include "php.h"
#include "sapi/embed/php_embed.h"

static pthread_mutex_t lock = PTHREAD_MUTEX_INITIALIZER;
static char output[65536];
static size_t used;
static int overflow;
#define LOG_TAG "GlavTVPhp86"
static void log_php(const char *message, int priority) {
    (void)priority;
    __android_log_write(ANDROID_LOG_ERROR, LOG_TAG, message ? message : "PHP startup error");
}
static void log_stage(const char *stage, int page) {
    __android_log_print(ANDROID_LOG_INFO, LOG_TAG, "%s probe=%d", stage, page);
}

static size_t capture(const char *text, size_t size) {
    if (size > sizeof(output)-1-used) { overflow=1; return 0; }
    memcpy(output+used,text,size);
    used+=size;
    output[used]=0;
    return size;
}

JNIEXPORT jbyteArray JNICALL
Java_com_glavtvnext_player_NativePhp86_probe(JNIEnv *env, jobject self, jint page) {
    (void)self;
    if (page<1 || page>4) return NULL;
    if (pthread_mutex_lock(&lock)!=0) return NULL;
    used=0; overflow=0; output[0]=0;
    char name[]="glavtv-php86";
    char *argv[]={name,NULL};
    jbyteArray result=NULL;
    // Install logging before SAPI startup: early fatal errors cannot be caught in Kotlin.
    php_embed_module.log_message=log_php;
    php_embed_module.php_ini_ignore=1;
    php_embed_module.php_ini_ignore_cwd=1;
    log_stage("init begin",page);
    // Fixed offline test only; no scripts, URLs or provider input.
    if (php_embed_init(1,argv)==SUCCESS) {
        log_stage("init complete",page);
        size_t (*old_write)(const char*,size_t)=php_embed_module.ub_write;
        php_embed_module.ub_write=capture;
        sapi_module.ub_write=capture;
        volatile int ok=0;
        log_stage("eval begin",page);
        zend_first_try {
            const char *code=page==1
                ? "echo PHP_VERSION, '|', json_encode(['page'=>1,'total'=>2]);"
                : page==2
                ? "echo PHP_VERSION, '|', json_encode(['page'=>2,'total'=>2]);"
                : page==3
                ? "echo PHP_VERSION, '|', json_encode(['loopback'=>gethostbyname('127.0.0.1'),'json'=>extension_loaded('json'),'session'=>extension_loaded('session'),'filter'=>extension_loaded('filter'),'zlib'=>extension_loaded('zlib'),'dns_records'=>function_exists('dns_get_record'),'dns_mx'=>function_exists('dns_get_mx'),'dns_mx_alias'=>function_exists('getmxrr'),'hostname_resolution'=>function_exists('gethostbyname'),'opcache_enabled'=>(bool)ini_get('opcache.enable'),'provider_extensions'=>array_values(array_filter(['curl','mbstring','simplexml','dom','sqlite3','zip','openssl','iconv','gd'],fn($ext)=>extension_loaded($ext)))]);"
                : "echo '<channel><title>PHP catalogue probe</title><template>icon-table</template><pager><current>1</current><pages>2</pages><total>2</total></pager><items><item><title>', htmlspecialchars('Test & sample', ENT_XML1, 'UTF-8'), '</title><quality>1080p</quality><enclosures><enclosure type=\"video/mp4\" url=\"https://example.org/sample.mp4\"/></enclosures></item></items></channel>';";
            ok=zend_eval_string((char*)code,NULL,"GlavTV PHP 8.6 offline probe")==SUCCESS;
        } zend_catch { ok=0; } zend_end_try();
        log_stage(ok ? "eval complete" : "eval failed",page);
        php_embed_shutdown();
        log_stage("shutdown complete",page);
        php_embed_module.ub_write=old_write;
        sapi_module.ub_write=old_write;
        if(ok && !overflow && used>0){
            result=(*env)->NewByteArray(env,(jsize)used);
            if(result)(*env)->SetByteArrayRegion(env,result,0,(jsize)used,(const jbyte*)output);
        }
    } else { log_stage("init failed",page); }
    pthread_mutex_unlock(&lock);
    return result;
}
