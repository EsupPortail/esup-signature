package org.esupportail.esupsignature.service.utils.database;

import org.postgresql.Driver;
import org.postgresql.PGProperty;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.nio.file.FileStore;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Map;
import java.util.Properties;

@Service
public class DatabaseDiskService {

    private final String url;
    private final String dataDirectory;

    public DatabaseDiskService(@Value("${spring.datasource.url:}") String url,
                               @Value("${monitoring.postgresql-data-path:}") String dataDirectory) {
        this.url = url;
        this.dataDirectory = dataDirectory;
    }

    public Map<String, Object> getDiskMetrics() {
        try {
            if (dataDirectory != null && !dataDirectory.isBlank() && isLocalDatabase()) {
                Path path = Path.of(dataDirectory);
                if (path.isAbsolute() && Files.isDirectory(path)) {
                    FileStore fileStore = Files.getFileStore(path);
                    return Map.of("path", path.toString(), "free", fileStore.getUsableSpace(),
                            "total", fileStore.getTotalSpace());
                }
            }
        } catch (IOException | InvalidPathException | SecurityException exception) {
            return null;
        }
        return null;
    }

    private boolean isLocalDatabase() throws IOException {
        if (url == null || !url.startsWith("jdbc:postgresql:")) {
            return false;
        }
        Properties properties = Driver.parseURL(url, new Properties());
        if (properties == null) {
            return false;
        }
        String host = PGProperty.PG_HOST.get(properties);
        if ("localhost".equalsIgnoreCase(host)) {
            return true;
        }
        // Only resolve numeric addresses: a remote hostname must never trigger DNS or a connection.
        if (host != null && (host.matches("[0-9]+(\\.[0-9]+){3}") || (host.contains(":") && host.matches("\\[?[0-9a-fA-F:]+\\]?")))) {
            InetAddress inetAddress = InetAddress.getByName(host);
            return inetAddress.isLoopbackAddress() || NetworkInterface.getByInetAddress(inetAddress) != null;
        }
        return false;
    }
}
