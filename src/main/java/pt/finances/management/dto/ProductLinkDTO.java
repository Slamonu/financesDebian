package pt.finances.management.dto;

/**
 * A remembered product link (#111): {@code sourceName} is the line text exactly as it was asked about.
 */
public record ProductLinkDTO(String sourceName, Long productId, String productName) {
}
