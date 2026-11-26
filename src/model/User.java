 /*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package model;

/**
 *
 * @author loo chia hui
 */
import java.util.Objects;
public abstract class User {
    private String userId;
    private String name;
    
    public User(String userId,String name){
        setUserId(userId);
        setName(name);
    }
    
    public String getUserId(){
        return userId;
    }
    
    public void setUserId(String userId){
        if(userId==null||userId.trim().isEmpty()){
            throw new IllegalArgumentException("User ID cannot be blank.");
        }
        this.userId=userId.trim();
    }
    
    public String getName(){
        return name;
    }
    
    public void setName(String name){
        if(name==null||name.trim().isEmpty()){
            throw new IllegalArgumentException("Name cannot be blank.");
        }
        this.name=name.trim();
    }
    
    public abstract String getRoleSummary();
    
    public abstract boolean canManageQuestions();
    
    @Override
    public String toString(){
        return getRoleSummary();
    }
    
    @Override
    public boolean equals(Object obj){
        if(this==obj)
            return true;
        if(!(obj instanceof User))
            return false;
        User other=(User)obj;
        return Objects.equals(this.userId,other.userId);
    }
    
    @Override
    public int hashCode(){
        return Objects.hash(userId);
    }
}
