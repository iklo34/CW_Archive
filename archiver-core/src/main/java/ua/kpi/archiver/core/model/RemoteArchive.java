package ua.kpi.archiver.core.model;

/**
 * Архів, наданий у спільний доступ іншим вузлом: так його бачить отримувач у відповіді на LIST.
 *
 * @param id     ідентифікатор архіву в базі вузла-власника
 * @param name   ім'я файлу (недовірене значення, перед записом на диск очищується)
 * @param size   розмір файлу в байтах
 * @param sha256 очікувана контрольна сума для перевірки після завантаження
 */
public record RemoteArchive(long id, String name, long size, String sha256) {
}
