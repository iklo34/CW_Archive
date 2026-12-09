package ua.kpi.archiver.core.content;

import ua.kpi.archiver.core.model.FileEntry;
import ua.kpi.archiver.core.model.FolderEntry;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public class ChecksumVisitor implements ArchiveVisitor {

    private final Map<String, Long> checksums = new LinkedHashMap<>();
    private int withoutChecksum;

    @Override
    public void visitFile(FileEntry file) {
        if (file.getCrc32() == FileEntry.NO_CRC) {
            withoutChecksum++;
        } else {
            checksums.put(file.getRelativePath(), file.getCrc32());
        }
    }

    @Override
    public void visitFolder(FolderEntry folder) {
    }

    public Map<String, Long> getChecksums() {
        return Collections.unmodifiableMap(checksums);
    }

    public int getWithoutChecksumCount() {
        return withoutChecksum;
    }

    public String toSfv() {
        StringBuilder sb = new StringBuilder();
        checksums.forEach((path, crc) -> sb.append(path).append(' ').append(String.format("%08X", crc)).append('\n'));
        return sb.toString();
    }

    public List<String> mismatches(Map<String, Long> reference) {
        List<String> result = new ArrayList<>();
        reference.forEach((path, crc) -> {
            if (!Objects.equals(checksums.get(path), crc)) {
                result.add(path);
            }
        });
        return result;
    }
}
