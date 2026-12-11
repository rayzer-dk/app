<?php
// Run the actual original Invoker loader and dispatch, including its ProtectionList check.
// The test module is our own independent fixture; no network or third-party login.
$root=getenv('GLAVTV_RUNTIME');
if (!$root || !chdir($root.'/www/GlavTV')) exit(1);
require 'invoker.inc';
require 'lang/lang.inc';
require 'coretools/xml.inc';
$cfg=new ConfigFile('platform.ini');
$cfg->set('home_url','http://127.0.0.1:19090/GlavTV/');
$cfg->set('self_url','http://127.0.0.1:19090/GlavTV/?srv=compatdemo&req=startPage');
$lang=new LangTools('en');
$srv='compatdemo';
$req=($argv[1]??'page')==='search'?'search':'startPage';
$_GET=['srv'=>$srv,'req'=>$req,'page'=>'2','input'=>'Sample'];
$invoker=new Invoker($cfg,$lang);
$service=$invoker->loadService($srv);
$ch=$invoker->runService($service,$req);
echo XmlTools::toXml($ch);
