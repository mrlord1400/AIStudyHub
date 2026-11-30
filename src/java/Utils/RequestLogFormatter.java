package Utils;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.logging.Formatter;
import java.util.logging.LogRecord;

/**
 * Một dòng log: {@code thời-gian MỨC [mã-yêu-cầu] logger - nội dung}, kèm stack trace nếu có (Conv §5, §7).
 * Mã yêu cầu lấy từ {@link RequestContext}; "-" cho log ngoài request (khởi động, scheduler).
 * Chạy trên chính luồng đang log (ConsoleHandler đồng bộ) nên ThreadLocal còn nguyên.
 */
public class RequestLogFormatter extends Formatter {

    private static final DateTimeFormatter TIME
            = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS").withZone(ZoneId.systemDefault());

    @Override
    public String format(LogRecord record) {
        String id = RequestContext.get();
        StringBuilder sb = new StringBuilder(160);
        sb.append(TIME.format(Instant.ofEpochMilli(record.getMillis())))
                .append(' ').append(record.getLevel().getName())
                .append(" [").append(id == null ? "-" : id).append("] ")
                .append(record.getLoggerName()).append(" - ")
                .append(oneLine(formatMessage(record)))
                .append(System.lineSeparator());
        Throwable t = record.getThrown();
        if (t != null) {
            StringWriter sw = new StringWriter();
            t.printStackTrace(new PrintWriter(sw));
            sb.append(sw);
        }
        return sb.toString();
    }

    /** Giá trị do người dùng đưa vào (tên file, id...) không được tạo thêm dòng log giả. */
    static String oneLine(String s) {
        return s == null ? "" : s.replace('\r', ' ').replace('\n', ' ');
    }
}
