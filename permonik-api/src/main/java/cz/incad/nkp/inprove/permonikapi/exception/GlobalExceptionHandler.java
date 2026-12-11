package cz.incad.nkp.inprove.permonikapi.exception;

import java.util.HashMap;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
@Slf4j
public class GlobalExceptionHandler {

    @ExceptionHandler(org.apache.solr.client.solrj.SolrServerException.class)
    public ResponseEntity<?> handleSolrServerException(
            org.apache.solr.client.solrj.SolrServerException ex) {

        Map<String, Object> errorResponse = new HashMap<>();
        errorResponse.put("status", HttpStatus.INTERNAL_SERVER_ERROR.value());
        errorResponse.put(
                "message", "Error connecting to Solr server. Please contact the administrator.");

        log.error("Error connecting to Solr server", ex);

        return new ResponseEntity<>(errorResponse, HttpStatus.INTERNAL_SERVER_ERROR);
    }
}
