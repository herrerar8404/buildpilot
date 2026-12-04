package com.acdiorr.buildpilot.recipe;

import static com.acdiorr.buildpilot.recipe.RecipeModels.*;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController @RequiredArgsConstructor @RequestMapping("/api/v1")
public class RecipeController {
    private final RecipeService service;
    @GetMapping("/recipe-resources") public List<Catalog> catalog(){return service.catalog();}
    @PostMapping("/recipe-resources") public Catalog resource(@Valid @RequestBody CatalogInput r){return service.saveResource(null,r);}
    @PutMapping("/recipe-resources/{id}") public Catalog resource(@PathVariable Long id,@Valid @RequestBody CatalogInput r){return service.saveResource(id,r);}
    @GetMapping("/recipes") public List<Recipe> recipes(){return service.recipes();}
    @GetMapping("/recipes/{id}") public Recipe recipe(@PathVariable Long id){return service.recipe(id);}
    @PostMapping("/recipes") public Recipe create(@Valid @RequestBody SaveRecipe r){return service.save(null,r);}
    @PutMapping("/recipes/{id}") public Recipe save(@PathVariable Long id,@Valid @RequestBody SaveRecipe r){return service.save(id,r);}
    @PostMapping("/recipes/{id}/duplicate") public Recipe duplicate(@PathVariable Long id){return service.duplicate(id);}
    public record Activation(long expectedRevision,boolean active){}
    @PutMapping("/recipes/{id}/active") public Recipe active(@PathVariable Long id,@RequestBody Activation r){return service.activate(id,r.expectedRevision(),r.active());}
    @GetMapping("/construction-elements/{id}/recipe") public org.springframework.http.ResponseEntity<Application> application(@PathVariable Long id){
        var result=service.application(id);
        return result==null?org.springframework.http.ResponseEntity.noContent().build():org.springframework.http.ResponseEntity.ok(result);
    }
    @PostMapping("/construction-elements/{id}/recipe/preview") public Preview preview(@PathVariable Long id,@Valid @RequestBody Apply r){return service.preview(id,r);}
    @PutMapping("/construction-elements/{id}/recipe") public Application apply(@PathVariable Long id,@Valid @RequestBody Apply r){return service.apply(id,r);}
    @DeleteMapping("/construction-elements/{id}/recipe") @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT) public void remove(@PathVariable Long id,@RequestParam long expectedRevision){service.remove(id,expectedRevision);}
}
