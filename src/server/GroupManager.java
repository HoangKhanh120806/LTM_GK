package server;

import common.GroupInfo;
import common.Protocol;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

public class GroupManager {

    private final ConcurrentHashMap<String, GroupInfo> groups = new ConcurrentHashMap<>();
    private final ChatServer server;
    private int groupCounter = 0;

    public GroupManager(ChatServer server) {
        this.server = server;
    }

    /** Nạp lại toàn bộ nhóm và thành viên từ MySQL khi khởi động server. */
    public void loadFromDatabase() {
        groups.clear();
        int maxId = 0;
        for (GroupInfo g : server.getDb().loadAllGroups()) {
            groups.put(g.getGroupId(), g);
            if (g.getGroupId().startsWith("G")) {
                try {
                    int n = Integer.parseInt(g.getGroupId().substring(1));
                    if (n > maxId) maxId = n;
                } catch (NumberFormatException ignored) {
                }
            }
        }
        synchronized (this) {
            groupCounter = maxId;
        }
    }

    private synchronized String nextGroupId() {
        groupCounter++;
        return "G" + groupCounter;
    }

    public GroupInfo createGroup(String creatorId, String groupName) {
        String groupId = nextGroupId();
        GroupInfo group = new GroupInfo(groupId, groupName, creatorId);
        groups.put(groupId, group);
        server.getDb().saveNewGroup(group);
        broadcastGroupUpdated(group);
        return group;
    }

    public GroupInfo getGroup(String groupId) {
        return groups.get(groupId);
    }

    public Collection<GroupInfo> getAllGroups() {
        return groups.values();
    }

    /** Gửi lại toàn bộ nhóm mà client là thành viên ngay khi vừa đăng nhập. */
    public void sendUserGroupsOnLogin(String clientId) {
        for (GroupInfo group : groups.values()) {
            if (group.hasMember(clientId)) {
                sendGroupUpdatedTo(clientId, group);
            }
        }
    }

    public String addMember(String actorId, String groupId, String newMemberId) {
        GroupInfo group = groups.get(groupId);
        if (group == null) return "GROUP_NOT_FOUND";
        synchronized (group) {
            if (!group.hasMember(actorId)) return "NOT_A_MEMBER";
            if (server.getSession(newMemberId) == null
                    && server.getDb().getUsernameByClientId(newMemberId) == null) {
                return "CLIENT_NOT_FOUND";
            }
            if (group.hasMember(newMemberId)) return "ALREADY_MEMBER";
            group.addMember(newMemberId);
        }
        server.getDb().addGroupMember(groupId, newMemberId);
        broadcastGroupUpdated(group);
        broadcastGroupNotice(group,
                "@I18N:group_added|" + usernameOf(newMemberId) + "|" + usernameOf(actorId));
        return null;
    }

    public String kickMember(String actorId, String groupId, String targetId) {
        GroupInfo group = groups.get(groupId);
        if (group == null) return "GROUP_NOT_FOUND";
        synchronized (group) {
            if (!group.getLeaderId().equals(actorId)) return "NOT_LEADER";
            if (targetId.equals(actorId)) return "CANNOT_KICK_SELF";
            if (!group.hasMember(targetId)) return "NOT_A_MEMBER";
            group.removeMember(targetId);
        }
        server.getDb().removeGroupMember(groupId, targetId);
        notifyRemoved(targetId, groupId);
        broadcastGroupUpdated(group);
        broadcastGroupNotice(group,
                "@I18N:group_kicked|" + usernameOf(targetId) + "|" + usernameOf(actorId));
        return null;
    }

    public void leaveGroup(String clientId, String groupId) {
        GroupInfo group = groups.get(groupId);
        if (group == null) return;

        String leaverName = usernameOf(clientId);

        boolean dissolved;
        String newLeaderId = null;
        synchronized (group) {
            if (!group.hasMember(clientId)) return;
            boolean wasLeader = group.getLeaderId().equals(clientId);
            group.removeMember(clientId);
            dissolved = group.isEmpty();
            if (dissolved) {
                groups.remove(groupId);
            } else if (wasLeader) {
                newLeaderId = group.earliestRemainingMember();
                group.setLeaderId(newLeaderId);
            }
        }

        if (dissolved) {
            server.getDb().deleteGroup(groupId);
        } else {
            server.getDb().removeGroupMember(groupId, clientId);
            if (newLeaderId != null) {
                server.getDb().updateGroupLeader(groupId, newLeaderId);
            }
        }

        notifyRemoved(clientId, groupId);
        if (!dissolved) {
            broadcastGroupUpdated(group);
            broadcastGroupNotice(group, "@I18N:group_left|" + leaverName);
            if (newLeaderId != null) {
                broadcastGroupNotice(group, "@I18N:group_new_leader|" + usernameOf(newLeaderId));
            }
        }
    }

    public String dissolveGroup(String groupId) {
        GroupInfo group = groups.remove(groupId);
        if (group == null) return "GROUP_NOT_FOUND";
        server.getDb().deleteGroup(groupId);
        for (String memberId : new ArrayList<>(group.getMemberIds())) {
            ClientSession session = server.getSession(memberId);
            if (session != null) {
                session.send(Protocol.build(Protocol.DISSOLVE_GROUP, groupId));
            }
        }
        return null;
    }

    public String sendGroupMessage(String senderId, String groupId, String content) {
        GroupInfo group = groups.get(groupId);
        if (group == null) return "GROUP_NOT_FOUND";
        if (!group.hasMember(senderId)) return "NOT_A_MEMBER";

        ClientSession sender = server.getSession(senderId);
        String senderName = sender != null ? sender.getUsername() : usernameOf(senderId);
        String senderIp = sender != null ? sender.getIpAddress() : "?";
        String senderLang = sender != null ? sender.getLanguage() : server.getDb().getUserLanguage(senderId);
        String payload = Protocol.build(Protocol.GROUP_MSG, groupId, senderName + " [|" + senderLang + "]: " + content);

        for (String memberId : group.getMemberIds()) {
            ClientSession session = server.getSession(memberId);
            if (session != null) session.send(payload);
        }
        server.getDb().saveMessage(groupId, "GROUP", senderId, senderName, senderIp, senderLang, null, content, null);
        return null;
    }

    public String sendGroupFile(String senderId, String groupId, String filename, byte[] data) {
        GroupInfo group = groups.get(groupId);
        if (group == null) return "GROUP_NOT_FOUND";
        if (!group.hasMember(senderId)) return "NOT_A_MEMBER";

        ClientSession sender = server.getSession(senderId);
        String senderName = sender != null ? sender.getUsername() : usernameOf(senderId);
        String senderIp = sender != null ? sender.getIpAddress() : "?";
        String header = Protocol.build(Protocol.GROUP_FILE, groupId, senderName, filename);

        for (String memberId : group.getMemberIds()) {
            ClientSession session = server.getSession(memberId);
            if (session != null) session.sendFile(header, data);
        }
        long fileId = server.getDb().saveFile(groupId, senderId, senderName, filename, data);
        server.getDb().saveMessage(groupId, "GROUP", senderId, senderName, senderIp, null, null,
                filename, fileId > 0 ? fileId : null);
        return null;
    }

    public String usernameOf(String clientId) {
        ClientSession session = server.getSession(clientId);
        if (session != null) return session.getUsername();
        String dbName = server.getDb().getUsernameByClientId(clientId);
        return dbName != null ? dbName : clientId;
    }

    private String buildGroupUpdatedPayload(GroupInfo group) {
        StringBuilder memberList = new StringBuilder();
        for (String memberId : group.getMemberIds()) {
            if (memberList.length() > 0) memberList.append(",");
            memberList.append(memberId).append("=").append(usernameOf(memberId));
        }
        return Protocol.build(
                Protocol.GROUP_UPDATED, group.getGroupId(), group.getLeaderId(),
                memberList.toString(), group.getName());
    }

    private void sendGroupUpdatedTo(String clientId, GroupInfo group) {
        ClientSession session = server.getSession(clientId);
        if (session != null) {
            session.send(buildGroupUpdatedPayload(group));
        }
    }

    private void broadcastGroupUpdated(GroupInfo group) {
        String payload = buildGroupUpdatedPayload(group);
        for (String memberId : group.getMemberIds()) {
            ClientSession session = server.getSession(memberId);
            if (session != null) session.send(payload);
        }
    }

    private void broadcastGroupNotice(GroupInfo group, String text) {
        String payload = Protocol.build(Protocol.GROUP_NOTICE, group.getGroupId(), text);
        for (String memberId : new ArrayList<>(group.getMemberIds())) {
            ClientSession session = server.getSession(memberId);
            if (session != null) session.send(payload);
        }
    }

    private void notifyRemoved(String clientId, String groupId) {
        ClientSession session = server.getSession(clientId);
        if (session != null) {
            session.send(Protocol.build(Protocol.REMOVED_FROM_GROUP, groupId));
        }
    }
}
