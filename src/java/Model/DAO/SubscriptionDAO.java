package Model.DAO;

import Model.DTO.Tier;
import Model.DTO.Subscription;
import Utils.DBUtils;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

public class SubscriptionDAO {

    /** Gói của một tier, đọc từ DB; null nếu không có dòng nào. Dùng thay cho việc lấy cả bảng rồi lọc. */
    public Subscription getByTier(int tierId) {
        String sql = "SELECT * FROM subscriptions WHERE tier_id = ?";
        try (Connection conn = DBUtils.getConnection(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, tierId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                return new Subscription(
                        rs.getInt("tier_id"),
                        rs.getString("tier_name"),
                        rs.getInt("max_storage_mb"),
                        rs.getInt("ai_prompt_limit_per_day"),
                        rs.getDouble("price"),
                        rs.getInt("total_storage_mb"));
            }
        } catch (SQLException e) {
            throw new DataAccessException("SubscriptionDAO.getByTier failed", e);
        }
    }

    // Lấy toàn bộ các gói (Guest, Free, Premium) để hiển thị lên UI
    public List<Subscription> getAllSubscriptions() {
        List<Subscription> list = new ArrayList<>();
        String sql = "SELECT * FROM subscriptions";

        try (Connection conn = DBUtils.getConnection(); PreparedStatement ps = conn.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {

            while (rs.next()) {
                Subscription sub = new Subscription(
                        rs.getInt("tier_id"),
                        rs.getString("tier_name"),
                        rs.getInt("max_storage_mb"),
                        rs.getInt("ai_prompt_limit_per_day"),
                        rs.getDouble("price"),
                        rs.getInt("total_storage_mb")
                );
                list.add(sub);
            }
        } catch (Exception e) {
            throw new DataAccessException("SubscriptionDAO.getAllSubscriptions failed", e);
        }
        return list;
    }

    // Cập nhật cấu hình khi Admin bấm Lưu
    public boolean updateSubscription(Subscription sub) {
        String sql = "UPDATE subscriptions SET max_storage_mb = ?, ai_prompt_limit_per_day = ?, price = ?, total_storage_mb = ? WHERE tier_id = ?";
        try (Connection conn = DBUtils.getConnection(); PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setInt(1, sub.getMaxStorageMb());
            ps.setInt(2, sub.getAiPromptLimitPerDay());
            ps.setDouble(3, sub.getPrice());
            ps.setInt(4, sub.getTotalStorageMb());
            ps.setInt(5, sub.getTierId());

            int rowsAffected = ps.executeUpdate();
            return rowsAffected > 0;
        } catch (Exception e) {
            throw new DataAccessException("SubscriptionDAO.updateSubscription failed", e);
        }
    }
    
    /**
     * Cập nhật nhiều gói trong MỘT transaction: hoặc tất cả được ghi, hoặc không gói nào (F-11).
     * Mỗi gói phải khớp đúng 1 dòng, nếu không rollback.
     */
    public boolean updateSubscriptions(List<Subscription> subs) {
        String sql = "UPDATE subscriptions SET max_storage_mb = ?, ai_prompt_limit_per_day = ?, price = ?, total_storage_mb = ? WHERE tier_id = ?";
        try (Connection conn = DBUtils.getConnection()) {
            conn.setAutoCommit(false);
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                for (Subscription sub : subs) {
                    ps.setInt(1, sub.getMaxStorageMb());
                    ps.setInt(2, sub.getAiPromptLimitPerDay());
                    ps.setDouble(3, sub.getPrice());
                    ps.setInt(4, sub.getTotalStorageMb());
                    ps.setInt(5, sub.getTierId());
                    if (ps.executeUpdate() != 1) {
                        conn.rollback();
                        return false;
                    }
                }
                conn.commit();
                return true;
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            } finally {
                conn.setAutoCommit(true);
            }
        } catch (SQLException e) {
            throw new DataAccessException("SubscriptionDAO.updateSubscriptions failed", e);
        }
    }

    /**
     * Giá Premium theo coin nguyên (D-04), đọc trong transaction của service. KHÔNG có giá trị dự phòng (F-23):
     * thiếu gói hoặc giá âm -> DataAccessException để việc mua/gia hạn dừng thay vì tính sai tiền.
     * Giá lẻ được làm tròn LÊN (không bao giờ thu thiếu so với giá cấu hình).
     */
    public int getPremiumPriceCoins(Connection conn) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("SELECT price FROM subscriptions WHERE tier_id = " + Tier.PREMIUM);
                ResultSet rs = ps.executeQuery()) {
            if (!rs.next()) {
                throw new DataAccessException("Premium tier (tier_id=" + Tier.PREMIUM + ") not found");
            }
            java.math.BigDecimal price = rs.getBigDecimal("price");
            if (price == null || price.signum() < 0 || price.compareTo(java.math.BigDecimal.valueOf(Integer.MAX_VALUE)) > 0) {
                throw new DataAccessException("Premium price is not usable: " + price);
            }
            return price.setScale(0, java.math.RoundingMode.CEILING).intValueExact();
        }
    }

    public int getPremiumPriceCoins() {
        try (Connection conn = DBUtils.getConnection()) {
            return getPremiumPriceCoins(conn);
        } catch (SQLException e) {
            throw new DataAccessException("Premium price lookup failed", e);
        }
    }
}
