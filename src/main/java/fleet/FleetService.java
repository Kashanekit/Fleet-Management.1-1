package fleet;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import static fleet.Validation.*;

final class FleetService {
    private final FleetDao dao;
    FleetService(FleetDao dao) { this.dao=dao; }
    List<Row> find(Section s, Map<String,String> p) {
        String max=p.getOrDefault("maxMileage", "");
        return dao.find(s,search(p),optionalId(p.get("related")),
                max.isBlank() ? null : number(max,"Пробег",0,10_000_000));
    }
    Row summary() { return dao.summary(); }
    void save(Section s, Map<String,String> p) {
        Integer id=optionalId(p.get("id"));
        switch(s) {
            case DRIVERS -> {
                String name=text(p,"name","ФИО",100);
                if (!name.matches("[\\p{L}][\\p{L} .'-]*")) throw new ValidationException("ФИО: допустимы буквы, пробел, точка, дефис и апостроф.");
                dao.save(s,id,name);
            }
            case CARS -> {
                String model=text(p,"model","Марка и модель",80);
                String plate=text(p,"plate","Госномер",12).toUpperCase(Locale.ROOT);
                if (!plate.matches("[0-9]{4} [АВЕКМНОРСТХABEKMHOPCTX]{2}-[1-7]"))
                    throw new ValidationException("Госномер: формат 1234 АВ-7.");
                plate=normalizePlate(plate);
                int year=number(p.get("year"),"Год выпуска",1886,LocalDate.now().getYear());
                int mileage=number(p.get("mileage"),"Пробег",0,10_000_000);
                LocalDate last=date(p,"last","Последнее ТО"), next=date(p,"next","Следующее ТО");
                if (last.isAfter(LocalDate.now()) || !next.isAfter(last) || last.getYear()<year)
                    throw new ValidationException("Последнее ТО не раньше года выпуска и не в будущем; следующее ТО позже последнего.");
                dao.save(s,id,model,plate,year,mileage,last,next,optionalId(p.get("driver")));
            }
            case FINES -> dao.save(s,id,id(p.get("car")),pastDate(p),decimal(p,"amount","Сумма",10),text(p,"reason","Причина",250));
            case FUEL -> dao.save(s,id,id(p.get("car")),pastDate(p),decimal(p,"liters","Литры",8),decimal(p,"cost","Стоимость",10));
        }
    }
    void delete(Section s, Map<String,String> p) { dao.delete(s,id(p.get("id"))); }
    private static LocalDate pastDate(Map<String,String> p) {
        LocalDate d=date(p,"date","Дата");
        if (d.isAfter(LocalDate.now())) throw new ValidationException("Дата не может быть в будущем.");
        return d;
    }
    private static String normalizePlate(String s) {
        String latin="ABEKMHOPCTX", cyr="АВЕКМНОРСТХ";
        for (int i=0;i<latin.length();i++) s=s.replace(latin.charAt(i),cyr.charAt(i));
        return s;
    }
}
