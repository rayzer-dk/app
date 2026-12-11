<?php
// Independent offline test service. Not a redistributed third-party provider.
class CompatdemoService {
    private $cfg;
    function init(&$cfg,&$lang) {$this->cfg=$cfg;}
    function isProtectedRequest($req) {return false;}
    function protectRequest() {throw new RuntimeException('Unexpected protected request');}
    function startPage() {
        $page=max(1,min(2,(int)($_GET['page']??1)));
        $ch=new Channel('Compatibility demo');
        $ch->setSupportedTemplates('wall');
        $ch->set(Channel::LINK, $this->cfg->get('home_url').'?srv=compatdemo&req=startPage');
        $ch->addSearchSupport($this->cfg->get('home_url').'?srv=compatdemo&req=search');
        $ch->setPager(new Pager($page,1,2,2));
        $item=new Item('Sample '.$page,'Independent test media');
        $item->set(Item::THUMBNAIL,'https://example.org/poster.jpg');
        $item->addEnclosure('https://example.org/sample'.$page.'.mp4','video/mp4');
        $ch->addItem($item);return $ch;
    }
    function search() {
        $ch=new Channel('Search');$ch->setSupportedTemplates('wall');
        if (($_GET['input']??'')==='Sample')$ch->addItem(new Item('Sample match'));
        return $ch;
    }
}
