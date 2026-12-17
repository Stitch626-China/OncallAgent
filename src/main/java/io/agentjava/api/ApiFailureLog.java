package io.agentjava.api;

import jakarta.servlet.http.*;
import org.slf4j.*;

/** 统一记录接口异常：只带 requestId、路径、状态、异常类与脱敏消息，避免泄露请求体或凭据。 */
final class ApiFailureLog {
  private static final Logger LOG = LoggerFactory.getLogger(ApiFailureLog.class);

  private ApiFailureLog() {}

  static void warn(HttpServletRequest req, HttpServletResponse res, Throwable error) {
    LOG.warn(line(req, res, error));
  }

  static void error(HttpServletRequest req, HttpServletResponse res, Throwable error) {
    LOG.error(line(req, res, error));
  }

  private static String line(HttpServletRequest req, HttpServletResponse res, Throwable error) {
    String message = error.getMessage() == null ? "" : error.getMessage();
    message = message.replaceAll("[\\r\\n]+", " ")
        .replaceAll("(?i)(token|password|secret|authorization)=([^&\\s]+)", "$1=***");
    if (message.length() > 300) message = message.substring(0, 300);
    StackTraceElement[] trace = error.getStackTrace();
    return "event=\"api.failure\" requestId=\"" + req.getAttribute("requestId") + "\" path=\""
        + req.getRequestURI() + "\" status=\"" + res.getStatus() + "\" error=\""
        + error.getClass().getSimpleName() + "\" location=\""
        + (trace.length == 0 ? "" : trace[0].toString()) + "\""
        + (message.isBlank() ? "" : " message=\"" + message + "\"");
  }
}
