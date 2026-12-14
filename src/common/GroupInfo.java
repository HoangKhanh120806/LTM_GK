package common;

import java.util.ArrayList;
import java.util.List;

/** Model 1 nhóm chat: id, tên, trưởng nhóm và danh sách thành viên. */
public class GroupInfo {

    private final String groupId;
    private final String name;
    private String leaderId;

    private final List<String> memberIds = new ArrayList<>();
    // Theo thứ tự gia nhập, dùng để chuyển quyền trưởng nhóm (mục 3.2)
    private final List<String> joinOrder = new ArrayList<>();

    public GroupInfo(String groupId, String name, String leaderId) {
        this.groupId = groupId;
        this.name = name;
        this.leaderId = leaderId;
        addMember(leaderId);
    }

    public String getGroupId() {
        return groupId;
    }

    public String getName() {
        return name;
    }

    public String getLeaderId() {
        return leaderId;
    }

    public void setLeaderId(String leaderId) {
        this.leaderId = leaderId;
    }

    public List<String> getMemberIds() {
        return memberIds;
    }

    public boolean hasMember(String clientId) {
        return memberIds.contains(clientId);
    }

    public void addMember(String clientId) {
        if (!hasMember(clientId)) {
            memberIds.add(clientId);
            joinOrder.add(clientId);
        }
    }

    public void removeMember(String clientId) {
        memberIds.remove(clientId);
        joinOrder.remove(clientId);
    }

    public boolean isEmpty() {
        return memberIds.isEmpty();
    }

    public String earliestRemainingMember() {
        return joinOrder.isEmpty() ? null : joinOrder.get(0);
    }
}