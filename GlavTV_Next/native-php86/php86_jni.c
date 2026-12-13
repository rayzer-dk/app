#include <jni.h>
#include <android/log.h>
#include <pthread.h>
#include <unistd.h>
#include <fcntl.h>
#include <errno.h>
#include <string.h>
#include "php.h"
#include "sapi/embed/php_embed.h"

static pthread_mutex_t lock = PTHREAD_MUTEX_INITIALIZER;
// Keep the maximum below Android Messenger's transaction limit.
static char output[262144];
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
Java_com_glavtvnext_player_NativePhp86_probe(JNIEnv *env, jobject self, jint page, jstring directory) {
    (void)self;
    log_stage("JNI entered",page);
    if (page<1 || page>7 || directory==NULL) return NULL;
    if (pthread_mutex_lock(&lock)!=0) return NULL;
    const char *path=(*env)->GetStringUTFChars(env,directory,NULL);
    // Android may permit traversal of the initial cwd without read access.
    // O_PATH preserves a directory handle without requiring read permission.
    int saved=open(".",O_PATH|O_DIRECTORY|O_CLOEXEC);
    if(saved<0) __android_log_print(ANDROID_LOG_ERROR,LOG_TAG,"save cwd failed: errno=%d",errno);
    int entered=(path!=NULL && saved>=0 && chdir(path)==0);
    if(!entered) __android_log_print(ANDROID_LOG_ERROR,LOG_TAG,"enter probe cwd failed: errno=%d",errno);
    if(path!=NULL)(*env)->ReleaseStringUTFChars(env,directory,path);
    if(!entered){if(saved>=0)close(saved);pthread_mutex_unlock(&lock);return NULL;}
    used=0; overflow=0; output[0]=0;
    char name[]="glavtv-php86";
    char *argv[]={name,NULL};
    jbyteArray result=NULL;
    // Install logging before SAPI startup: early fatal errors cannot be caught in Kotlin.
    php_embed_module.log_message=log_php;
    php_embed_module.php_ini_ignore=1;
    php_embed_module.php_ini_ignore_cwd=1;
    log_stage("init begin",page);
    // Fixed entrypoints only; catalogue request data is validated by the bundled dispatcher.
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
                : page==4
                ? "echo '<channel><title>PHP catalogue probe</title><template>icon-table</template><pager><current>1</current><pages>2</pages><total>2</total></pager><items><item><title>', htmlspecialchars('Test & sample', ENT_XML1, 'UTF-8'), '</title><quality>1080p</quality><enclosures><enclosure type=\"video/mp4\" url=\"https://example.org/sample.mp4\"/></enclosures></item></items></channel>';"
                : page==5
                ? "require 'interfaces/channel.inc'; require 'interfaces/item.inc'; require 'coretools/xml.inc'; $srv='utils'; $cfg=new class {public function get($key,$default=null){return $default;}}; $lang=new class {public function msg($text){return $text;}}; $ch=new Channel('Compatibility test'); $ch->setSupportedTemplates('icon-table'); $ch->addSearchSupport('/GlavTV/?srv=example&req=search'); $ch->setPager(new Pager(1,10,3,25)); $item=new Item('Sample','Test'); $item->set(Item::THUMBNAIL,'https://example.org/poster.jpg'); $item->set(Item::QUALITY,'1080p'); $item->set(Item::TRANSLATION,'Original'); $item->addEnclosure('https://example.org/demo.m3u8','application/x-mpegURL'); $ch->addItem($item); echo XmlTools::toXml($ch);"
                : page==7
                ? "require 'glavtv-embedded.php';"
                : " $r=[]; $r['mbstring']=mb_strlen('Привет','UTF-8')===6 && mb_ereg('^[a-z]+$','abc')===true; $r['simplexml']=(string)simplexml_load_string('<root><name>Test</name></root>','SimpleXMLElement',LIBXML_NONET)->name==='Test'; $d=new DOMDocument(); $r['dom']=$d->loadXML('<root/>',LIBXML_NONET) && $d->documentElement->tagName==='root'; $db=new SQLite3(':memory:'); $r['sqlite3']=$db->querySingle('SELECT 6*7')===42; $db->close(); $key=str_repeat('k',32); $iv=str_repeat('i',16); $ct=openssl_encrypt('test','aes-256-cbc',$key,OPENSSL_RAW_DATA,$iv); $r['openssl']=openssl_decrypt($ct,'aes-256-cbc',$key,OPENSSL_RAW_DATA,$iv)==='test'; $r['curl']=((curl_version()['features'] & CURL_VERSION_SSL)!==0) && in_array('https',curl_version()['protocols'],true); $r['iconv']=iconv('UTF-8','UTF-16LE','AB')===\"A\\x00B\\x00\"; $im=imagecreatetruecolor(2,2); ob_start(); imagepng($im); $png=ob_get_clean(); $r['gd']=str_starts_with($png,\"\\x89PNG\"); $tmp=tempnam('.','ziptest-'); $zip=new ZipArchive(); $r['zip']=false; if($tmp!==false){try{if($zip->open($tmp,ZipArchive::OVERWRITE)===true){$zip->addFromString('test.txt','test');$zip->close();if($zip->open($tmp)===true){$r['zip']=$zip->getFromName('test.txt')==='test';$zip->close();}}}finally{unlink($tmp);}} echo json_encode($r);";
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
    if(fchdir(saved)!=0){log_stage("directory restore failed",page);result=NULL;}
    close(saved);
    pthread_mutex_unlock(&lock);
    return result;
}
