<?php
// Independent transport fixture, never a provider implementation.
if (!class_exists('Invoker')) {
    class ConfigFile {
        private $values=[];
        function __construct($path){}
        function set($key,$value){$this->values[$key]=$value;}
        function get($key,$default=''){return $this->values[$key]??$default;}
    }
    class LangTools {function __construct($lang){}}
    class Channel {}
    class Invoker {
        function __construct($cfg,$lang){}
        function loadService($id){if($id!=='compatdemo')throw new RuntimeException('fixture');return new stdClass();}
        function runService($service,$method){if($method!=='startPage'||($_GET['page']??'')!=='2')throw new RuntimeException('fixture');return new Channel();}
    }
    class XmlTools {
        static function toXml($object){return '<channel><title>Embedded transport fixture</title><items><item><title>Sample 2</title></item></items></channel>';}
    }
}
