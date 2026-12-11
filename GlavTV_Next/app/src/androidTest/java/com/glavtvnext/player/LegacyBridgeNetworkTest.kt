package com.glavtvnext.player
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import java.net.ServerSocket
import java.net.InetAddress
import kotlin.concurrent.thread
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LegacyBridgeNetworkTest{
 @Test fun loopbackXmlNavigation(){
    ServerSocket(0,4,InetAddress.getByName("127.0.0.1")).use{server->
        server.soTimeout=15000
        val error=AtomicReference<Throwable?>(null)
        val worker=thread(isDaemon=true){
            try{
                repeat(2){
                    server.accept().use{s->
                        s.soTimeout=5000
                        val input=s.getInputStream().bufferedReader()
                        val first=input.readLine().orEmpty()
                        while(!input.readLine().isNullOrEmpty()){}
                        val payload=if(first.contains("/catalog/films"))"""<channel><title>Films</title><item><title>Demo</title><enclosure url="https://example.org/demo.mp4" type="video/mp4"/></item></channel>""" else """<channel><title>Services</title><item><title>Studio</title><link>/catalog/films</link></item></channel>"""
                        val data=payload.toByteArray(Charsets.UTF_8)
                        val header="HTTP/1.1 200 OK\r\nContent-Type: application/xml\r\nContent-Length: "+data.size+"\r\nConnection: close\r\n\r\n"
                        s.getOutputStream().apply{write(header.toByteArray());write(data);flush()}
                    }
                }
            }catch(t:Throwable){error.set(t)}
        }
        try{
            val base="http://127.0.0.1:"+server.localPort+"/catalog/"
            val root=runBlocking{fetchLegacyPage(base,base)}
            assertEquals("Services",root.title)
            val filmPage=runBlocking{fetchLegacyPage(base,requireNotNull(root.nodes.single().link))}
            assertEquals("Films",filmPage.title)
            assertEquals("https://example.org/demo.mp4",filmPage.nodes.single().media.single().url)
            worker.join(3000)
            assertFalse(worker.isAlive)
            assertNull(error.get())
        }finally{server.close();worker.join(1000)}
    }
 }
}
