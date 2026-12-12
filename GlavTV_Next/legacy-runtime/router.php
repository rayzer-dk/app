<?php
declare(strict_types=1);
// Only user-approved local services/methods are dispatched through the original entrypoint.
// No installation, account, proxy, configuration or arbitrary PHP endpoints are exposed.
function fail(int $code, string $msg): never {
    http_response_code($code);
    header('Content-Type: application/xml; charset=utf-8');
    echo '<message><caption>GlavTV runtime</caption><text>'.htmlspecialchars($msg, ENT_XML1, 'UTF-8').'</text></message>';
    exit;
}
$root = getenv('GLAVTV_RUNTIME');
$host = $_SERVER['HTTP_HOST'] ?? '';
if (!$root || !preg_match('/^(127\.0\.0\.1|localhost):[0-9]{1,5}$/D', $host) ||
    ($_SERVER['REMOTE_ADDR'] ?? '') !== '127.0.0.1') fail(403, 'Local access only');
if (($_SERVER['REQUEST_METHOD'] ?? '') !== 'GET') fail(405,'GET only');
$uri = parse_url($_SERVER['REQUEST_URI'] ?? '/', PHP_URL_PATH);
try { $approved = json_decode(file_get_contents($root.'/approved-services.json'), true, 16, JSON_THROW_ON_ERROR); }
catch (Throwable $e) { fail(500,'Invalid local policy'); }
if (!is_array($approved)) fail(500,'Invalid policy');
$services = [];
foreach ($approved as $entry) {
    $id = $entry['id'] ?? '';
    if (!is_string($id) || !preg_match('/^[a-zA-Z][a-zA-Z0-9_]{0,40}$/D',$id) || $id === 'utils') continue;
    $module = $root.'/www/GlavTV/services/'.$id.'/'.$id.'Service.inc';
    if (!is_file($module) || !is_array($entry['methods'] ?? null)) continue;
    $services[$id]=$entry;
}
// Serve only known image files from approved module directories. Never expose PHP or config.
if (preg_match('#^/GlavTV/services/([a-zA-Z][a-zA-Z0-9_]{0,40})/([a-zA-Z0-9_-]+\.(?:png|jpe?g|webp|gif))$#D',$uri,$match)) {
    if (!isset($services[$match[1]])) fail(404,'Unknown service');
    $dir=realpath($root.'/www/GlavTV/services/'.$match[1]);
    $file=realpath($dir.'/'.$match[2]);
    if (!$file || dirname($file)!==$dir || !is_file($file) || filesize($file)>2*1024*1024) fail(404,'Image unavailable');
    $ext=strtolower(pathinfo($file,PATHINFO_EXTENSION));
    $mime=['png'=>'image/png','jpg'=>'image/jpeg','jpeg'=>'image/jpeg','webp'=>'image/webp','gif'=>'image/gif'][$ext]??null;
    $info=@getimagesize($file);
    if (!$mime || !$info || ($info['mime']??'')!==$mime) fail(404,'Invalid image');
    header('Content-Type: '.$mime);
    header('X-Content-Type-Options: nosniff');
    header('Cache-Control: private, max-age=86400');
    readfile($file);exit;
}
if (!in_array($uri, ['/GlavTV/', '/GlavTV/index.php'], true)) fail(404, 'Unknown route');
if (!isset($_GET['srv'])) {
    header('X-GlavTV-Compatibility: 1');
    header('Content-Type: application/xml; charset=utf-8');
    echo '<channel><title>Разрешённые сервисы</title><template>icon-table</template><items>';
    foreach ($services as $id=>$entry) {
        $method=$entry['start'] ?? '';
        if (!is_string($method) || !in_array($method,$entry['methods'],true)) continue;
        $url='/GlavTV/?'.http_build_query(['srv'=>$id,'req'=>$method,'forcetpl'=>'xml']);
        echo '<item><title>'.htmlspecialchars((string)($entry['title']??$id),ENT_XML1,'UTF-8').'</title><link>'.htmlspecialchars($url,ENT_XML1,'UTF-8').'</link>';
        if (is_file($root.'/www/GlavTV/services/'.$id.'/logo.png')) echo '<thumbnail>/GlavTV/services/'.$id.'/logo.png</thumbnail>';
        echo '</item>';
    }
    echo '</items></channel>';exit;
}
$srv=$_GET['srv']??''; $req=$_GET['req']??'';
if (!is_string($srv)||!is_string($req)||!isset($services[$srv])||
    !preg_match('/^[a-zA-Z][a-zA-Z0-9_]{0,60}$/D',$req)||
    preg_match('/^(save|set|delete|remove|reset|clear|uninstall|install|update|login|logout|auth|register|password|exec|proxy|prelogin|sortdesktop)/i',$req)||
    !in_array($req,$services[$srv]['methods'],true)) fail(403,'Method not approved');
$permitted=array_merge(['srv','req','forcetpl'], $services[$srv]['parameters']??[]);
foreach ($_GET as $key=>$value) {
    if (!in_array($key,$permitted,true)||!is_string($value)||strlen($value)>2048||
        preg_match('/^(token|cookie|authorization|password|api_?key)$/i',$key)) fail(403,'Parameter not approved');
}
$_GET['forcetpl']='xml';
$_SERVER['PHP_SELF']='/GlavTV/index.php';
$_SERVER['_']=PHP_BINARY;
if (!chdir($root.'/www/GlavTV')) fail(500,'Runtime not found');
// Preserve the original invocation and its access checks; never call service methods directly.
require 'index.php';
