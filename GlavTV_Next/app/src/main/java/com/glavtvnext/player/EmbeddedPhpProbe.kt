package com.glavtvnext.player

import android.content.Context
import java.io.File
import net.glavnee.glavtv.server.PhpEngine

/**
 * Offline JNI ABI validation only. Never executes supplied provider modules or arbitrary scripts.
 * Not invoked by the normal application. Call from instrumentation off the main thread.
 */
internal object EmbeddedPhpProbe {
    @Synchronized fun run(context:Context, page:Int):String {
        require(page in 1..3)
        val root=File(context.filesDir,"php-abi-probe-v1")
        val scripts=File(root,"www/GlavTV").apply{check(mkdirs()||isDirectory)}
        val ini=File(root,"php-server").apply{check(mkdirs()||isDirectory)}
        val tmp=File(ini,"tmp").apply{check(mkdirs()||isDirectory)}
        File(ini,"php.ini").writeText("""
            [PHP]
            memory_limit=32M
            max_execution_time=5
            display_errors=0
            log_errors=0
            allow_url_fopen=0
            allow_url_include=0
            enable_dl=0
            disable_functions=exec,shell_exec,system,passthru,popen,proc_open
            date.timezone=UTC
        """.trimIndent())
        File(scripts,"probe.php").writeText("""
            <?php
            ${'=(int)(${'['page'] ?? 0);
            echo '<channel><title>PHP ABI probe</title><pager><current>'.$page.'</current><pages>3</pages></pager><items><item><title>'.htmlspecialchars(PHP_VERSION,ENT_XML1,'UTF-8').'</title></item></items></channel>';
        """.trimIndent())
        val output=PhpEngine(context.applicationContext).runScript("probe.php","page="+page,scripts.absolutePath+"/",ini.absolutePath+"/",tmp.absolutePath)
        check(!output.isNullOrBlank() && output.length<=65536){"Invalid PHP probe output"}
        return output
    }
}
}page=(int)($_GET['page'] ?? 0);
            echo '<channel><title>PHP ABI probe</title><pager><current>'.${'.'</current><pages>3</pages></pager><items><item><title>'.htmlspecialchars(PHP_VERSION,ENT_XML1,'UTF-8').'</title></item></items></channel>';
        """.trimIndent())
        val output=PhpEngine(context.applicationContext).runScript("probe.php","page="+page,scripts.absolutePath+"/",ini.absolutePath+"/",tmp.absolutePath)
        check(!output.isNullOrBlank() && output.length<=65536){"Invalid PHP probe output"}
        return output
    }
}
}page.'</current><pages>3</pages></pager><items><item><title>'.htmlspecialchars(PHP_VERSION,ENT_XML1,'UTF-8').'</title></item></items></channel>';
        """.trimIndent())
        val output=PhpEngine(context.applicationContext).runScript("probe.php","page="+page,scripts.absolutePath+"/",ini.absolutePath+"/",tmp.absolutePath)
        check(!output.isNullOrBlank() && output.length<=65536){"Invalid PHP probe output"}
        return output
    }
}
}_GET['page'] ?? 0);
            echo '<channel><title>PHP ABI probe</title><pager><current>'.$page.'</current><pages>3</pages></pager><items><item><title>'.htmlspecialchars(PHP_VERSION,ENT_XML1,'UTF-8').'</title></item></items></channel>';
        """.trimIndent())
        val output=PhpEngine(context.applicationContext).runScript("probe.php","page="+page,scripts.absolutePath+"/",ini.absolutePath+"/",tmp.absolutePath)
        check(!output.isNullOrBlank() && output.length<=65536){"Invalid PHP probe output"}
        return output
    }
}
}page=(int)(${'['page'] ?? 0);
            echo '<channel><title>PHP ABI probe</title><pager><current>'.${'.'</current><pages>3</pages></pager><items><item><title>'.htmlspecialchars(PHP_VERSION,ENT_XML1,'UTF-8').'</title></item></items></channel>';
        """.trimIndent())
        val output=PhpEngine(context.applicationContext).runScript("probe.php","page="+page,scripts.absolutePath+"/",ini.absolutePath+"/",tmp.absolutePath)
        check(!output.isNullOrBlank() && output.length<=65536){"Invalid PHP probe output"}
        return output
    }
}
}page.'</current><pages>3</pages></pager><items><item><title>'.htmlspecialchars(PHP_VERSION,ENT_XML1,'UTF-8').'</title></item></items></channel>';
        """.trimIndent())
        val output=PhpEngine(context.applicationContext).runScript("probe.php","page="+page,scripts.absolutePath+"/",ini.absolutePath+"/",tmp.absolutePath)
        check(!output.isNullOrBlank() && output.length<=65536){"Invalid PHP probe output"}
        return output
    }
}
}_GET['page'] ?? 0);
            echo '<channel><title>PHP ABI probe</title><pager><current>'.${'.'</current><pages>3</pages></pager><items><item><title>'.htmlspecialchars(PHP_VERSION,ENT_XML1,'UTF-8').'</title></item></items></channel>';
        """.trimIndent())
        val output=PhpEngine(context.applicationContext).runScript("probe.php","page="+page,scripts.absolutePath+"/",ini.absolutePath+"/",tmp.absolutePath)
        check(!output.isNullOrBlank() && output.length<=65536){"Invalid PHP probe output"}
        return output
    }
}
}page.'</current><pages>3</pages></pager><items><item><title>'.htmlspecialchars(PHP_VERSION,ENT_XML1,'UTF-8').'</title></item></items></channel>';
        """.trimIndent())
        val output=PhpEngine(context.applicationContext).runScript("probe.php","page="+page,scripts.absolutePath+"/",ini.absolutePath+"/",tmp.absolutePath)
        check(!output.isNullOrBlank() && output.length<=65536){"Invalid PHP probe output"}
        return output
    }
}
