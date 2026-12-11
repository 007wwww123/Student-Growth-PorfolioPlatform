package com.college.growth.common.student.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.college.growth.common.security.IdCardCrypto;
import com.college.growth.common.student.entity.StuStudent;
import com.college.growth.common.student.mapper.StuStudentMapper;
import com.college.growth.common.util.TextUtils;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;

/**
 * 身份证号查重。
 *
 * <p>库里 {@code id_card} 明文列在 IdCardMigration 之后恒为 NULL，查重只能走
 * {@code id_card_hash}；但历史数据存在「未规范化就算哈希」的可能，所以每张卡同时用
 * 原始值和规范化值各算一个哈希去匹配。查询保留明文列 OR 分支，是为了兼容尚未执行
 * 迁移的环境。</p>
 */
@Service
public class StudentIdCardChecker {

    /** 单次 IN 查询的卡号数量：500 张卡最多 1000 个哈希，远离驱动的参数上限。 */
    private static final int CHUNK = 500;

    private final StuStudentMapper studentMapper;

    public StudentIdCardChecker(StuStudentMapper studentMapper) {
        this.studentMapper = studentMapper;
    }

    /**
     * 找出已经建档的身份证号。
     *
     * @param rawCards 表格里的原始值（可能带空格、末位是小写 x）
     * @return 规范化卡号 → 已建档学生；同一张卡命中多行时取第一条
     */
    public Map<String, StuStudent> findConflicts(Collection<String> rawCards) {
        if (rawCards == null || rawCards.isEmpty()) {
            return Map.of();
        }
        Map<String, Set<String>> hashesByCard = new LinkedHashMap<>();
        Map<String, String> cardByHash = new HashMap<>();
        for (String raw : rawCards) {
            if (TextUtils.isBlank(raw)) {
                continue;
            }
            String card = IdCardCrypto.normalize(raw);
            if (TextUtils.isBlank(card)) {
                continue;
            }
            Set<String> hashes = hashesByCard.computeIfAbsent(card, key -> new LinkedHashSet<>());
            for (String candidate : List.of(raw, card)) {
                String hash = IdCardCrypto.hash(candidate);
                hashes.add(hash);
                cardByHash.putIfAbsent(hash, card);
            }
        }
        if (hashesByCard.isEmpty()) {
            return Map.of();
        }
        List<String> cards = new ArrayList<>(hashesByCard.keySet());
        Map<String, StuStudent> conflicts = new HashMap<>();
        for (int from = 0; from < cards.size(); from += CHUNK) {
            List<String> chunk = new ArrayList<>(cards.subList(from, Math.min(from + CHUNK, cards.size())));
            Set<String> hashes = new LinkedHashSet<>();
            for (String card : chunk) {
                hashes.addAll(hashesByCard.get(card));
            }
            List<StuStudent> hits = studentMapper.selectList(Wrappers.<StuStudent>lambdaQuery()
                    .select(StuStudent::getId, StuStudent::getStudentNo, StuStudent::getClassCode,
                            StuStudent::getIdCardHash, StuStudent::getIdCard)
                    .and(wrapper -> wrapper.in(StuStudent::getIdCardHash, hashes)
                            .or().in(StuStudent::getIdCard, chunk)));
            for (StuStudent hit : hits) {
                String card = hit.getIdCardHash() == null ? null : cardByHash.get(hit.getIdCardHash());
                if (card == null) {
                    card = IdCardCrypto.normalize(hit.getIdCard());
                }
                if (card != null) {
                    conflicts.putIfAbsent(card, hit);
                }
            }
        }
        return conflicts;
    }
}
