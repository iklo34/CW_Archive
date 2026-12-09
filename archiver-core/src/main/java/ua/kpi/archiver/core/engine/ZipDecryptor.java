package ua.kpi.archiver.core.engine;

import net.lingala.zip4j.ZipFile;
import net.lingala.zip4j.exception.ZipException;
import net.lingala.zip4j.model.FileHeader;
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry;
import ua.kpi.archiver.core.security.PasswordRequiredException;
import ua.kpi.archiver.core.security.PasswordVault;

import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Collection;

final class ZipDecryptor implements Closeable {

    private final Path archive;
    private final PasswordVault passwords;
    private final ZipFile zip;

    private ZipDecryptor(Path archive, PasswordVault passwords, String password) {
        this.archive = archive;
        this.passwords = passwords;
        this.zip = new ZipFile(archive.toFile(), password.toCharArray());
        zip.setCharset(StandardCharsets.UTF_8);
    }

    static boolean isEncrypted(ZipArchiveEntry entry) {
        return !entry.isDirectory() && entry.getGeneralPurposeBit().usesEncryption();
    }

    static ZipDecryptor openIfNeeded(Path archive, Collection<ZipArchiveEntry> entries, PasswordVault passwords)
            throws IOException {
        if (entries.stream().noneMatch(ZipDecryptor::isEncrypted)) {
            return null;
        }
        String password = passwords.get(archive);
        if (password == null || password.isEmpty()) {
            throw new PasswordRequiredException(archive, password != null);
        }
        ZipDecryptor decryptor = new ZipDecryptor(archive, passwords, password);
        try {
            for (ZipArchiveEntry entry : entries) {
                if (isEncrypted(entry)) {
                    decryptor.open(entry).close();
                }
            }
            return decryptor;
        } catch (IOException | RuntimeException e) {
            decryptor.forgetPassword();
            decryptor.close();
            throw e;
        }
    }

    InputStream open(ZipArchiveEntry entry) throws IOException {
        if (entry.getGeneralPurposeBit().usesStrongEncryption()) {
            throw new IOException("Непідтримуваний спосіб шифрування: " + entry.getName());
        }
        FileHeader header = zip.getFileHeader(entry.getName());
        if (header == null) {
            throw new IOException("Запис не знайдено: " + entry.getName());
        }
        try {
            return zip.getInputStream(header);
        } catch (ZipException e) {
            if (e.getType() == ZipException.Type.WRONG_PASSWORD) {
                forgetPassword();
                throw new PasswordRequiredException(archive, true);
            }
            throw e;
        }
    }

    void forgetPassword() {
        passwords.forget(archive);
    }

    @Override
    public void close() throws IOException {
        zip.close();
    }
}
