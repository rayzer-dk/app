<?php
// Fixed, bundled entrypoint. No dynamic include paths from request parameters.
// The local approval policy must be created after reviewing an authorized module.
// No default provider approval, no credentials imported, no bypass of Invoker protection.
error_reporting(E_ALL & ~E_DEPRECATED);
ini_set('display_errors','0');
ini_set('log_errors','0');
function gtv_embedded_message($text) {
    return '<message><caption>GlavTV</caption><text>'.htmlspecialchars($text, ENT_XML1, 'UTF-8').'</text></message>';
}
function gtv_embedded_catalogue() {
    global $cfg, $lang, $srv;
    $base='https://glavtv.local/GlavTV/';
    $raw=file_get_contents('glavtv-request.json');
    if (!is_string($raw) || strlen($raw)>16384) throw new RuntimeException('Request');
    $query=json_decode($raw,true,16,JSON_THROW_ON_ERROR);
    if (!is_array($query)) throw new RuntimeException('Request');
    // Internal diagnostics only: compile tokens without evaluating provider code.
    if($query===['__audit'=>true]){
        $count=0;$failed=[];
        $it=new RecursiveIteratorIterator(new RecursiveDirectoryIterator('services',FilesystemIterator::SKIP_DOTS));
        foreach($it as $file){
            if(!$file->isFile()||$file->isLink()||!preg_match('/\.(inc|php)$/i',$file->getFilename()))continue;
            if(++$count>1000||$file->getSize()>2097152)throw new RuntimeException('Audit limit');
            try{token_get_all(file_get_contents($file->getPathname()),TOKEN_PARSE);}
            catch(ParseError $e){$failed[]=$file->getPathname();}
        }
        return json_encode(['php'=>PHP_VERSION,'files'=>$count,'failed'=>$failed],JSON_THROW_ON_ERROR);
    }
    $policy=[];
    if (is_file('glavtv-approved.json')) {
        if (filesize('glavtv-approved.json')>262144) throw new RuntimeException('Policy');
        $policy=json_decode(file_get_contents('glavtv-approved.json'),true,16,JSON_THROW_ON_ERROR);
        if (!is_array($policy) || count($policy)>200) throw new RuntimeException('Policy');
    }
    $services=[];
    $blocked='/^(save|set|delete|remove|reset|clear|uninstall|install|update|login|logout|auth|register|password|exec|proxy|prelogin|sortdesktop|crack|bypass|decode|token|cookie|protect|toggle|confirm)/i';
    foreach($policy as $row){
        if(!is_array($row))throw new RuntimeException('Policy');
        $id=$row['id']??'';
        $start=$row['start']??'';
        $methods=$row['methods']??null;
        $parameters=$row['parameters']??[];
        if(!is_string($id)||!preg_match('/^[a-z][a-z0-9_]{0,40}$/D',$id)||$id==='utils'||isset($services[$id])||
           !is_array($methods)||!is_array($parameters)||!is_string($start)||!in_array($start,$methods,true))throw new RuntimeException('Policy');
        foreach($methods as $method)if(!is_string($method)||!preg_match('/^[A-Za-z][A-Za-z0-9_]{0,60}$/D',$method)||preg_match($blocked,$method))throw new RuntimeException('Policy');
        foreach($parameters as $key)if(!is_string($key)||!preg_match('/^[A-Za-z][A-Za-z0-9_]{0,40}$/D',$key)||preg_match('/^(password|token|cookie|authorization|api_?key)$/i',$key))throw new RuntimeException('Policy');
        if(is_file("services/$id/".$id."Service.inc"))$services[$id]=$row;
    }
    if(!isset($query['srv'])){
        if($query!==[])return gtv_embedded_message('Invalid catalogue route');
        if(!$services)return gtv_embedded_message('No reviewed and approved local catalogues');
        $xml='<channel><title>Original catalogues</title><template>icon-table</template><items>';
        foreach($services as $id=>$row){
            $link=$base.'?'.http_build_query(['srv'=>$id,'req'=>$row['start']]);
            $xml.='<item><title>'.htmlspecialchars((string)($row['title']??$id),ENT_XML1,'UTF-8').'</title><link>'.htmlspecialchars($link,ENT_XML1,'UTF-8').'</link></item>';
        }
        return $xml.'</items></channel>';
    }
    $id=$query['srv'];$method=$query['req']??'';
    if(!is_string($id)||!is_string($method)||!isset($services[$id])||!in_array($method,$services[$id]['methods'],true))return gtv_embedded_message('Catalogue method is not approved');
    $allowed=array_merge(['srv','req','forcetpl'],$services[$id]['parameters']??[]);
    foreach($query as $key=>$value){
        if(!in_array($key,$allowed,true)||!is_string($value)||strlen($value)>2048)return gtv_embedded_message('Catalogue parameter is not approved');
    }
    $srv=$id;
    $_GET=$query;$_GET['forcetpl']='xml';$_POST=[];
    require_once 'invoker.inc';
    require_once 'lang/lang.inc';
    require_once 'coretools/xml.inc';
    $cfg=new ConfigFile('platform.ini');
    $cfg->set('home_url',$base);
    $cfg->set('home_disk',getcwd().DIRECTORY_SEPARATOR);
    $cfg->set('resource_url',$base.'templates/');
    $cfg->set('resource_disk',getcwd().'/templates/');
    $cfg->set('service_url',$base.'?srv='.$id.'&forcetpl=xml');
    $cfg->set('utils_url',$base.'?forcetpl=xml');
    $cfg->set('self_url',$base.'?'.http_build_query($_GET));
    $cfg->set('useLocalPath',0);
    $cfg->set('cfgPath',dirname(getcwd()).'/GlavTV-cfg');
    if(is_file($cfg->get('cfgPath').'/config.ini'))$cfg->mergeFile($cfg->get('cfgPath').'/config.ini');
    $cfg->set('swPlatform','android');
    $lang=new LangTools('en');
    if(class_exists('Logger'))Logger::init($cfg);
    $invoker=new Invoker($cfg,$lang);
    $service=$invoker->loadService($id);
    // Keep the original loader's protection and authorization handling.
    $object=$invoker->runService($service,$method);
    if(!$object instanceof Channel)return gtv_embedded_message('Provider did not return a catalogue');
    return XmlTools::toXml($object);
}
ob_start();
try{$result=gtv_embedded_catalogue();}
catch(Throwable $e){$result=gtv_embedded_message('Catalogue execution failed');}
ob_end_clean();
echo $result;
