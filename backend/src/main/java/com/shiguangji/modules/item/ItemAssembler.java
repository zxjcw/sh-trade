package com.shiguangji.modules.item;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.shiguangji.common.dto.Dtos.HistoryEventDto;
import com.shiguangji.common.dto.Dtos.ItemDto;
import com.shiguangji.common.dto.Dtos.ItemImageDto;
import com.shiguangji.common.entity.AppUser;
import com.shiguangji.common.entity.Category;
import com.shiguangji.common.entity.Favorite;
import com.shiguangji.common.entity.Item;
import com.shiguangji.common.entity.ItemHistory;
import com.shiguangji.common.entity.ItemImage;
import com.shiguangji.common.mapper.AppUserMapper;
import com.shiguangji.common.mapper.CategoryMapper;
import com.shiguangji.common.mapper.FavoriteMapper;
import com.shiguangji.common.mapper.ItemHistoryMapper;
import com.shiguangji.common.mapper.ItemImageMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * 物品聚合：分类名、卖家、图片、履历、收藏状态。
 * 列表场景走 toDtoList，分类/卖家/图片/履历/收藏各一次批量查询，避免 N+1。
 */
@Component
@RequiredArgsConstructor
public class ItemAssembler {

    /** 分类名缓存 60 秒过期，管理员改名后最迟 1 分钟生效。 */
    private static final long CATEGORY_CACHE_TTL_MS = 60_000L;

    private final CategoryMapper categoryMapper;
    private final AppUserMapper userMapper;
    private final ItemImageMapper imageMapper;
    private final ItemHistoryMapper historyMapper;
    private final FavoriteMapper favoriteMapper;

    private final Map<Long, CachedName> categoryCache = new ConcurrentHashMap<>();

    private record CachedName(String name, long expiresAt) {
    }

    public ItemDto toDto(Item item, Long viewerId) {
        return toDtoList(List.of(item), viewerId).get(0);
    }

    /** 批量装配：5 次查询产出整页 DTO。 */
    public List<ItemDto> toDtoList(List<Item> items, Long viewerId) {
        if (items == null || items.isEmpty()) {
            return List.of();
        }
        List<Long> itemIds = items.stream().map(Item::getItemId).toList();
        List<Long> categoryIds = items.stream().map(Item::getCategoryId)
                .filter(Objects::nonNull).distinct().toList();
        List<Long> holderIds = items.stream().map(Item::getCurrentHolderId)
                .filter(Objects::nonNull).distinct().toList();

        Map<Long, Category> categories = categoryIds.isEmpty() ? Map.of()
                : categoryMapper.selectBatchIds(categoryIds).stream()
                        .collect(Collectors.toMap(Category::getCategoryId, category -> category));
        Map<Long, AppUser> holders = holderIds.isEmpty() ? Map.of()
                : userMapper.selectBatchIds(holderIds).stream()
                        .collect(Collectors.toMap(AppUser::getUserId, user -> user));

        Map<Long, List<ItemImage>> imagesByItem = imageMapper.selectList(
                        new LambdaQueryWrapper<ItemImage>()
                                .in(ItemImage::getItemId, itemIds)
                                .eq(ItemImage::getStatus, "active")
                                .orderByDesc(ItemImage::getIsCover)
                                .orderByAsc(ItemImage::getSortOrder)
                                .orderByAsc(ItemImage::getImageId))
                .stream().collect(Collectors.groupingBy(ItemImage::getItemId));

        List<ItemHistory> historyRows = historyMapper.selectList(new LambdaQueryWrapper<ItemHistory>()
                .in(ItemHistory::getItemId, itemIds)
                .orderByAsc(ItemHistory::getEventTime)
                .orderByAsc(ItemHistory::getHistoryId));
        Map<Long, List<ItemHistory>> historyByItem = historyRows.stream()
                .collect(Collectors.groupingBy(ItemHistory::getItemId));
        Map<Long, String> historyUserNames = new HashMap<>();
        List<Long> historyUserIds = historyRows.stream().map(ItemHistory::getRelatedUserId)
                .filter(Objects::nonNull).distinct().toList();
        if (!historyUserIds.isEmpty()) {
            userMapper.selectBatchIds(historyUserIds)
                    .forEach(user -> historyUserNames.put(user.getUserId(), user.getNickname()));
        }

        Set<Long> favoriteItemIds = viewerId == null ? Set.of()
                : favoriteMapper.selectList(new LambdaQueryWrapper<Favorite>()
                        .eq(Favorite::getUserId, viewerId)
                        .in(Favorite::getItemId, itemIds))
                .stream().map(Favorite::getItemId).collect(Collectors.toSet());

        List<ItemDto> result = new ArrayList<>(items.size());
        for (Item item : items) {
            Category category = categories.get(item.getCategoryId());
            AppUser holder = holders.get(item.getCurrentHolderId());
            List<ItemImageDto> images = imagesByItem.getOrDefault(item.getItemId(), List.of())
                    .stream().map(this::imageDto).toList();
            Integer coverSeed = images.stream()
                    .filter(img -> Boolean.TRUE.equals(img.isCover()) && img.seed() != null)
                    .map(ItemImageDto::seed).findFirst().orElse(null);
            List<HistoryEventDto> history = historyByItem.getOrDefault(item.getItemId(), List.of())
                    .stream()
                    .map(h -> new HistoryEventDto(h.getHistoryId(), h.getEventType(), h.getEventTime(),
                            h.getDescription(), h.getOrderNo(),
                            h.getRelatedUserId() == null ? null : historyUserNames.get(h.getRelatedUserId())))
                    .toList();
            result.add(new ItemDto(item.getItemId(), item.getTitle(), item.getCategoryId(),
                    category == null ? null : category.getName(), item.getPrice(), item.getOriginalPrice(),
                    item.getPurchasePrice(), item.getConditionCode(), item.getDescription(), item.getStatus(),
                    item.getSource(), item.getNotesTag(), item.getCurrentHolderId(),
                    holder == null ? null : holder.getNickname(), holder == null ? null : holder.getCreditScore(),
                    coverSeed, images, history, item.getCreatedAt(), item.getUpdatedAt(),
                    item.getRejectReason(), favoriteItemIds.contains(item.getItemId())));
        }
        return result;
    }

    public ItemImageDto imageDto(ItemImage image) {
        Integer seed = null;
        String url = null;
        String path = image.getPath();
        if (path != null && path.startsWith("seed:")) {
            try {
                seed = Integer.parseInt(path.substring(5));
            } catch (NumberFormatException ignored) {
                seed = Math.abs(path.hashCode() % 24) + 1;
            }
        } else {
            url = path;
        }
        return new ItemImageDto(image.getImageId(), seed, Boolean.TRUE.equals(image.getIsCover()),
                image.getStatus(), url);
    }

    public AppUser user(Long userId) {
        return userMapper.selectById(userId);
    }

    public String categoryName(Long categoryId) {
        if (categoryId == null) {
            return null;
        }
        long now = System.currentTimeMillis();
        CachedName cached = categoryCache.get(categoryId);
        if (cached != null && cached.expiresAt() > now) {
            return cached.name();
        }
        Category category = categoryMapper.selectById(categoryId);
        String name = category == null ? null : category.getName();
        categoryCache.put(categoryId, new CachedName(name, now + CATEGORY_CACHE_TTL_MS));
        return name;
    }
}
