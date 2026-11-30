package Listener;

import Utils.AppConfig;
import Utils.RequestLogFormatter;
import java.util.logging.ConsoleHandler;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.servlet.ServletContextEvent;
import javax.servlet.ServletContextListener;

/**
 * Gắn {@link RequestLogFormatter} (mã yêu cầu trong mỗi dòng) cho mọi logger của ứng dụng (T5.2). Khai báo trong
 * web.xml, không dùng @WebListener, để chạy trước các listener khác.
 *
 * Vì sao không dùng logging.properties của webapp: handler do Tomcat dựng đọc tên formatter bằng class loader
 * của hệ thống, không thấy class của webapp, và lặng lẽ quay về SimpleFormatter. Gắn bằng code thì chắc chắn.
 * Logger của ứng dụng nằm dưới 5 package gốc ({@link #ROOTS}); mức log lấy từ config {@code LOG_LEVEL}
 * (mặc định INFO; ví dụ FINE để xem thêm). Log của Tomcat không bị đụng tới.
 */
public class LoggingListener implements ServletContextListener {

    static final String[] ROOTS = {"Controller", "Filter", "Listener", "Model", "Utils"};

    /** JUL only keeps weak references to loggers: hold the five roots so their configuration is not garbage collected. */
    private static final Logger[] ROOT_LOGGERS = new Logger[ROOTS.length];

    static {
        for (int i = 0; i < ROOTS.length; i++) {
            ROOT_LOGGERS[i] = Logger.getLogger(ROOTS[i]);
        }
    }

    private Handler handler;

    @Override
    public void contextInitialized(ServletContextEvent sce) {
        handler = install(levelFromConfig());
    }

    @Override
    public void contextDestroyed(ServletContextEvent sce) {
        if (handler != null) {
            uninstall(handler);
            handler = null;
        }
    }

    /** Gắn một ConsoleHandler (stderr, tức catalina.out) với formatter của ứng dụng. */
    public static Handler install(Level level) {
        ConsoleHandler h = new ConsoleHandler();
        h.setFormatter(new RequestLogFormatter());
        h.setLevel(Level.ALL);
        install(h, level);
        return h;
    }

    /** Gắn handler tuỳ ý (dùng cho kiểm thử). */
    public static void install(Handler h, Level level) {
        for (Logger logger : ROOT_LOGGERS) {
            logger.setUseParentHandlers(false);
            logger.setLevel(level);
            logger.addHandler(h);
        }
    }

    public static void uninstall(Handler h) {
        for (Logger logger : ROOT_LOGGERS) {
            logger.removeHandler(h);
            logger.setUseParentHandlers(true);
        }
        h.close();
    }

    private static Level levelFromConfig() {
        String configured = AppConfig.get("LOG_LEVEL", "INFO");
        try {
            return Level.parse(configured.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            Logger.getLogger(LoggingListener.class.getName())
                    .log(Level.WARNING, "LOG_LEVEL is not a java.util.logging level, using INFO");
            return Level.INFO;
        }
    }
}
