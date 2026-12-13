<?php
// Independent offline module exercised by the user's original Invoker and serializer.
class CompatdemoService {
    function init(&$cfg,&$lang){}
    function isProtectedRequest($req){return false;}
    function protectRequest(){throw new RuntimeException('Unexpected protected request');}
    function startPage(){
        $ch=new Channel('Original dispatcher');
        $ch->setSupportedTemplates('wall');
        $ch->setPager(new Pager(2,1,2,2));
        $ch->addItem(new Item('Sample 2'));
        return $ch;
    }
}
